package com.branrod.crossednomad.gametest;

import com.branrod.crossednomad.CrossedNomad;
import com.branrod.crossednomad.entity.NamedCrewCrossedEntity;
import com.branrod.crossednomad.registry.ModEntities;
import com.branrod.crossednomad.util.CrossedNaturalPathProbe;
import com.branrod.crossednomad.util.CrossedNavigationHelper;
import com.branrod.crossednomad.util.CrossedTerrainCoordinator;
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

/** Active autonomous staircase, separate lower lane, no injected route or movement command. */
public final class NamedCrewSharedApproachGameTests implements FabricGameTest {
    @GameTest(templateName = "crossed_nomad_gametest:large_empty", batchId = "p43_shared_approach", tickLimit = 600, required = true)
    public void materialEmptyFollowerApproachesSeparateLowerStandDuringActiveStair(TestContext c) {
        for (int x=1;x<=30;x++) for (int z=2;z<=13;z++) {
            c.setBlockState(new BlockPos(x,0,z), Blocks.BEDROCK);
            c.setBlockState(new BlockPos(x,1,z), Blocks.STONE);
        }
        for (int x=6;x<=30;x++) for (int z=6;z<=13;z++) for (int y=2;y<=8;y++) {
            c.setBlockState(new BlockPos(x,y,z), Blocks.BEDROCK);
        }
        // This independent fixture adds a separate lower lane. The original
        // staircase geometry and builder's x<=5 approach remain untouched.
        // Walls prevent vanilla from choosing the old outside-template detour.
        for(int y=2;y<=8;y++) {
            for(int z=1;z<=5;z++) {
                c.setBlockState(new BlockPos(7,y,z),Blocks.BEDROCK);
                c.setBlockState(new BlockPos(30,y,z),Blocks.BEDROCK);
            }
            for(int x=7;x<=30;x++) c.setBlockState(new BlockPos(x,y,1),Blocks.BEDROCK);
        }
        PlayerEntity player=c.createMockPlayer(GameMode.SURVIVAL);
        player.refreshPositionAndAngles(c.getAbsolute(new Vec3d(20.5,9,12.5)),0,0);
        player.setInvulnerable(true); player.setOnGround(true);
        var builder=spawn(c,new BlockPos(5,2,6),player);
        var follower=spawn(c,new BlockPos(8,2,3),player);
        follower.addCommandTag("crossed_nomad.ground_pursuit_debug");
        follower.setAiDisabled(true);
        while (follower.consumeBuildBlock()) {}
        var builderId=builder.getUuid(); var followerId=follower.getUuid();
        var origin=follower.getPos();
        var lowerY=follower.getBlockPos().getY();
        var laneMinX=c.getAbsolutePos(new BlockPos(7,2,3)).getX();
        var laneMaxZ=c.getAbsolutePos(new BlockPos(7,2,5)).getZ();
        var upperY=c.getAbsolutePos(new BlockPos(6,9,12)).getY();
        var wallX=c.getAbsolutePos(new BlockPos(6,9,12)).getX();
        int initialMaterial=builder.getBuildBlocksAvailable();
        int[] activation={-1}, activeSamples={0}, sharedSamples={0}, activeProbes={0}, admittedYields={0}, prefix={0}, settled={0};
        boolean[] landed=new boolean[6];
        double[] progress={0}, playerTravel={0};
        long[] lastProbes={0};
        Vec3d[] previous={builder.getPos(),follower.getPos(),player.getPos()};
        c.runAtEveryTick(()->{
            int tick=(int)c.getTick();
            player.move(MovementType.SELF,new Vec3d(tick%100<50?.055:-.055,-.08,0));
            playerTravel[0]+=player.getPos().distanceTo(previous[2]); previous[2]=player.getPos();
            c.assertTrue(builder.isAlive() && follower.isAlive() && builder.getUuid().equals(builderId)
                    && follower.getUuid().equals(followerId) && builder.getTarget()==player && follower.getTarget()==player,
                    "original actors or live target changed");
            for (var mob : java.util.List.of(builder,follower)) {
                int i=mob==builder?0:1;
                c.assertTrue(mob.getPos().distanceTo(previous[i])<=1.15D,"nonphysical displacement");
                c.assertTrue(!c.getWorld().getBlockCollisions(mob,mob.getBoundingBox().contract(.015D)).iterator().hasNext(),
                        "actor intersects terrain "+mob.getPos());
            }
            c.assertTrue(follower.getBuildBlocksAvailable()==0 && follower.getTraversalGoal().getConstructionStarts()==0
                    && follower.getTraversalGoal().getBreachStarts()==0,"follower must not modify terrain");
            int count=0;
            for(int x=1;x<=5;x++) for(int z=2;z<=13;z++) for(int y=2;y<=8;y++) {
                BlockPos p=new BlockPos(x,y,z);
                if(c.getWorld().getBlockState(c.getAbsolutePos(p)).isOf(Blocks.COBBLESTONE)) {
                    count++;
                    c.assertTrue(x==5 && z>=7 && z<=12 && y==z-5,"unexpected support "+p);
                }
            }
            int ordered=0;
            for(int i=0;i<6;i++) {
                BlockPos support=c.getAbsolutePos(new BlockPos(5,2+i,7+i));
                if(c.getWorld().getBlockState(support).isOf(Blocks.COBBLESTONE)) {
                    c.assertTrue(ordered==i,"nonmonotonic support");
                    ordered++;
                    if(i>0)c.assertTrue(landed[i-1],"support placed before prior real touchdown");
                    if(builder.isOnGround() && builder.getBlockPos().equals(support.up())) landed[i]=true;
                }
            }
            c.assertTrue(ordered==count,"off-route support");
            prefix[0]=ordered;
            String lease=CrossedTerrainCoordinator.getSharedRouteDebugSummary(follower,player.getBlockPos(),player.getUuid());
            String builderLease=CrossedTerrainCoordinator.getSharedRouteDebugSummary(builder,player.getBlockPos(),player.getUuid());
            boolean shared=lease.contains("other:") && builderLease.contains("self:")
                    && CrossedTerrainCoordinator.shouldYieldToSharedRoute(follower,player.getBlockPos(),player.getUuid());
            boolean active=shared && !lease.contains("other:COMPLETED") && !builderLease.contains("self:COMPLETED");
            if(activation[0]<0 && tick%10==0) {
                Path observed=CrossedNaturalPathProbe.findFreshPathTo(follower,player,1);
                StringBuilder nodes=new StringBuilder();
                if(observed!=null) for(int i=0;i<observed.getLength();i++) nodes.append(observed.getNode(i).getBlockPos().toShortString()).append(';');
                CrossedNomad.LOGGER.info("P43_APPROACH_PRE tick={} active={} lease={} builderLease={} builder={} follower={} onGround={} player={} path={} complete={} safe={} nodes={}",
                        tick,active,lease,builderLease,builder.getPos(),follower.getPos(),follower.isOnGround(),player.getPos(),
                        observed==null?null:observed.getEnd(),observed!=null&&observed.reachesTarget(),
                        observed!=null&&CrossedNavigationHelper.isEntireTerrainSafePath(follower,observed,follower.getMaximumPlannedDrop()),nodes);
            }
            if(activation[0]<0 && active) {
                Path path=CrossedNaturalPathProbe.findFreshPathTo(follower,player,1);
                if(path!=null && !path.reachesTarget() && path.getEnd()!=null
                        && CrossedNavigationHelper.isEntireTerrainSafePath(follower,path,follower.getMaximumPlannedDrop())) {
                    // This is a witness only: it is never installed or used to drive the mob.
                    int separateNodes=0;
                    for(int i=0;i<path.getLength();i++) {
                        BlockPos node=path.getNode(i).getBlockPos();
                        if(node.getY()!=lowerY || node.getX()<laneMinX || node.getZ()>laneMaxZ) break;
                        if(node.getX()>=origin.x+3.5 && CrossedNavigationHelper.isValidGroundPos(c.getWorld(),node)) separateNodes++;
                    }
                    if(separateNodes>0 && path.getEnd().getBlockPos().getSquaredDistance(player.getBlockPos())+1
                            < follower.getBlockPos().getSquaredDistance(player.getBlockPos())) {
                        activation[0]=tick;
                        lastProbes[0]=follower.getTraversalGoal().getFreshProbeCount();
                        CrossedNomad.LOGGER.info("P43_APPROACH_WITNESS tick={} follower={} player={} end={} length={} separateNodes={} lease={} builder={}",
                                tick,follower.getPos(),player.getPos(),path.getEnd().getBlockPos(),path.getLength(),separateNodes,lease,builder.getPos());
                        follower.setAiDisabled(false); follower.setTarget(player);
                    }
                }
            }
            if(activation[0]>=0) {
                c.assertTrue(follower.getBlockPos().getY()==lowerY && follower.getBlockPos().getX()>=laneMinX
                        && follower.getBlockPos().getZ()<=laneMaxZ,"follower entered active work footprint or left lower lane: "+follower.getPos());
                c.assertTrue(builder.getPos().distanceTo(follower.getPos())>=2.0D,"follower physically crowded builder");
                if(shared) {
                    sharedSamples[0]++;
                    if(active) activeSamples[0]++;
                    progress[0]=Math.max(progress[0],follower.getX()-origin.x);
                    long probes=follower.getTraversalGoal().getFreshProbeCount();
                    if(active && probes>lastProbes[0]) activeProbes[0]++;
                    if(probes>lastProbes[0] && follower.getTraversalGoal().getDebugStateKey().contains("|probe=USABLE")
                            && follower.getNavigation().isIdle()) admittedYields[0]++;
                    lastProbes[0]=probes;
                    if(progress[0]>=3.0 && follower.isOnGround() && follower.getNavigation().isIdle()
                            && follower.getPos().distanceTo(previous[1])<.1) settled[0]++;
                }
                if(tick%20==0) CrossedNomad.LOGGER.info("P43_APPROACH_TRACE tick={} actor={} builder={} prefix={} active={} progress={} idle={} probes={} state={} lease={}",
                        tick,follower.getPos(),builder.getPos(),ordered,active,progress[0],follower.getNavigation().isIdle(),
                        follower.getTraversalGoal().getFreshProbeCount(),follower.getTraversalGoal().getDebugStateKey(),lease);
            }
            previous[0]=builder.getPos(); previous[1]=follower.getPos();
            if(builder.isOnGround() && builder.getBlockPos().getY()>=upperY && builder.getBlockPos().getX()>=wallX) {
                c.assertTrue(prefix[0]==6 && landed[5] && builder.getBuildBlocksAvailable()==initialMaterial-6,
                        "builder must physically finish original staircase unpinned");
                c.assertTrue(activation[0]>=0 && activeSamples[0]>=1 && activeProbes[0]>=1 && sharedSamples[0]>=20 && playerTravel[0]>=3,
                        "UNQUALIFIED no separate native route during active construction: activation="+activation[0]+" samples="+activeSamples[0]+" activeProbes="+activeProbes[0]+" sharedSamples="+sharedSamples[0]+" travel="+playerTravel[0]);
                CrossedNomad.LOGGER.info("P43_APPROACH_RESULT tick={} activeSamples={} activeProbes={} sharedSamples={} admittedIdleUsable={} progress={} settled={} follower={} builder={} travel={}",
                        tick,activeSamples[0],activeProbes[0],sharedSamples[0],admittedYields[0],progress[0],settled[0],follower.getPos(),builder.getPos(),playerTravel[0]);
                c.assertTrue(progress[0]>=3.0 && settled[0]>=3,
                        "active shared route suppressed safe separate staging approach: progress="+progress[0]+" settled="+settled[0]+" admittedIdleUsable="+admittedYields[0]);
                builder.discard();follower.discard();player.discard();c.complete();
            }
            if(tick>=480)c.throwGameTestException("UNQUALIFIED builder not on deck: prefix="+prefix[0]+" activation="+activation[0]+" actor="+builder.getPos()+" action="+builder.getTerrainDebugSummary());
        });
    }

    private static NamedCrewCrossedEntity spawn(TestContext c,BlockPos p,PlayerEntity player) {
        var mob=c.spawnEntity(ModEntities.NAMED_CREW_CROSSED,p);
        GameTestEntityAccess.restoreDefaultGoals(mob); GameTestEntityAccess.clearTargetGoals(mob);
        mob.refreshPositionAndAngles(c.getAbsolute(new Vec3d(p.getX()+.5,p.getY(),p.getZ()+.5)),-90,0);
        mob.setPersistent(); mob.setOnGround(true); mob.refreshBuildBlockBudget(); mob.setTarget(player); return mob;
    }
}
