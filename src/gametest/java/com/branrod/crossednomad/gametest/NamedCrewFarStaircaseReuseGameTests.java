package com.branrod.crossednomad.gametest;

import com.branrod.crossednomad.CrossedNomad;
import com.branrod.crossednomad.entity.NamedCrewCrossedEntity;
import com.branrod.crossednomad.registry.ModEntities;
import com.branrod.crossednomad.util.CrossedNaturalPathProbe;
import com.branrod.crossednomad.util.CrossedNavigationHelper;
import com.branrod.crossednomad.util.CrossedNavigationRequest;
import net.minecraft.entity.ai.pathing.Path;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.block.Blocks;
import net.minecraft.entity.MovementType;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.test.GameTest;
import net.minecraft.test.TestContext;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.GameMode;
import java.util.List;
import java.util.UUID;

/** Real pursuit creates the stair; no injected plan or placed supports in the fixture. */
public final class NamedCrewFarStaircaseReuseGameTests implements FabricGameTest {
    private static final String ARENA = "crossed_nomad_gametest:far_stair_empty";

    @GameTest(templateName = ARENA, batchId = "p43_far_completed_staircase_reuse", tickLimit = 1450, required = true)
    public void namedFollowersReuseActualStaircaseWithFarMovingPlayer(TestContext c) {
        runCompletedStaircase(c, false);
    }

    @GameTest(templateName = ARENA, batchId = "p43_far_completed_staircase_reuse", tickLimit = 1450, required = true)
    public void blockedCompletedStaircaseRevokesExactOwnedLocalPaths(TestContext c) {
        runCompletedStaircase(c, true);
    }

    private void runCompletedStaircase(TestContext c, boolean blockAfterAdoption) {
        for (int x=1;x<=90;x++) for (int z=2;z<=13;z++) {
            c.setBlockState(new BlockPos(x,0,z),Blocks.BEDROCK);
            c.setBlockState(new BlockPos(x,1,z),Blocks.STONE);
        }
        for (int x=6;x<=90;x++) for(int z=6;z<=13;z++) for(int y=2;y<=8;y++) {
            c.setBlockState(new BlockPos(x,y,z),Blocks.BEDROCK);
        }
        PlayerEntity player=c.createMockPlayer(GameMode.SURVIVAL);
        player.refreshPositionAndAngles(c.getAbsolute(new Vec3d(20.5,9,12.5)),0,0);
        player.setInvulnerable(true);player.setOnGround(true);
        NamedCrewCrossedEntity builder=spawn(c,new BlockPos(5,2,6),player);
        NamedCrewCrossedEntity a=spawn(c,new BlockPos(3,2,6),player), b=spawn(c,new BlockPos(2,2,5),player);
        // Isolate route generation from the separately investigated crowd-body issue.
        // The same original followers are later released onto the real completed world.
        for (var follower:List.of(a,b)) { follower.setAiDisabled(true); emptyMaterial(follower); }
        UUID[] original={builder.getUuid(),a.getUuid(),b.getUuid()};
        int initialMaterial=builder.getBuildBlocksAvailable();
        int upperY=c.getAbsolutePos(new BlockPos(6,9,12)).getY(), wallX=c.getAbsolutePos(new BlockPos(6,9,12)).getX();
        int[] committed={0}, builderUpper={-1}, aUpper={-1}, bUpper={-1}, released={-1};
        boolean[] returning={false};
        boolean[] lowerAdmissionWitness={false,false};
        Path[] blockedPaths=new Path[2];
        long[] blockedRequests={-1L,-1L};
        int[] blockedAt={-1};
        BlockPos localDeck=c.getAbsolutePos(new BlockPos(6,9,12));
        double farX=c.getAbsolute(new Vec3d(70.5,9,12.5)).x;
        double returnX=c.getAbsolute(new Vec3d(66.5,9,12.5)).x;
        double maxX=c.getAbsolute(new Vec3d(77.5,9,12.5)).x;
        boolean[] landed=new boolean[6];
        Vec3d[] previous={builder.getPos(),a.getPos(),b.getPos()};
        double[] playerTravel={0};Vec3d[] lastPlayer={player.getPos()};
        c.runAtEveryTick(()->{
            int tick=(int)c.getTick();
            double dx;
            if(builderUpper[0]<0) dx=tick%100<50?.055:-.055;
            else {
                if(player.getX()>=maxX) returning[0]=true;
                if(player.getX()<=returnX) returning[0]=false;
                dx=returning[0]?-.22:.22;
            }
            player.move(MovementType.SELF,new Vec3d(dx,-.08,0));
            c.assertTrue(player.getBlockPos().getY()==upperY && player.getPos().distanceTo(lastPlayer[0])<=.45D, "runner must physically remain on upper deck: "+player.getPos());
            playerTravel[0]+=player.getPos().distanceTo(lastPlayer[0]);lastPlayer[0]=player.getPos();
            var actors=List.of(builder,a,b);
            for(int i=0;i<actors.size();i++){
                var mob=actors.get(i);
                c.assertTrue(mob.isAlive()&&mob.getUuid().equals(original[i])&&mob.getTarget()==player,
                        "original actor/target identity changed: "+i);
                c.assertTrue(mob.getPos().distanceTo(previous[i])<=1.15D,
                        "nonphysical actor displacement: "+i+" "+mob.getPos());
                c.assertTrue(!c.getWorld().getBlockCollisions(mob,mob.getBoundingBox().contract(.015D)).iterator().hasNext(),
                        "actor intersects terrain: "+i+" "+mob.getPos());
                previous[i]=mob.getPos();
            }
            int total=0;
            for(int x=1;x<=5;x++)for(int z=2;z<=13;z++)for(int y=2;y<=8;y++){
                BlockPos p=new BlockPos(x,y,z);
                if(c.getWorld().getBlockState(c.getAbsolutePos(p)).isOf(Blocks.COBBLESTONE)){
                    total++;
                    c.assertTrue(x==5&&z>=7&&z<=12&&y==z-5,
                            "nonreusable or off-certificate support "+p+" at tick "+tick);
                }
            }
            int prefix=0;
            for(int i=0;i<6;i++){
                BlockPos support=c.getAbsolutePos(new BlockPos(5,2+i,7+i));
                if(c.getWorld().getBlockState(support).isOf(Blocks.COBBLESTONE)){
                    c.assertTrue(prefix==i,"support skipped its predecessor");prefix++;
                    if(i>0)c.assertTrue(landed[i-1],"next support committed before previous physical touchdown: "+i);
                    if(builder.isOnGround()&&builder.getBlockPos().equals(support.up())) landed[i]=true;
                }
            }
            c.assertTrue(total==prefix,"only ordered staircase supports may exist");
            if(prefix!=committed[0]){
                CrossedNomad.LOGGER.info("P43_STAIR_COMMIT tick={} prefix={} actor={} material={}",tick,prefix,builder.getPos(),builder.getBuildBlocksAvailable());
                committed[0]=prefix;
            }
            if(tick%20==0)CrossedNomad.LOGGER.info("P43_STAIR_TRACE tick={} builder={} action={} prefix={} a={} b={}",tick,builder.getPos(),builder.getTerrainDebugSummary(),prefix,a.getPos(),b.getPos());
            if(builderUpper[0]<0&&onDeck(builder,upperY,wallX)){
                c.assertTrue(prefix==6&&landed[5],"builder reached deck without six real stair touchdowns");
                c.assertTrue(builder.getBuildBlocksAvailable()==initialMaterial-6,"six supports must consume six materials");
                builderUpper[0]=tick;
                // Preserve the original builder arena until its six real supports
                // are paid and physically traversed. Then complete the surrounding
                // floor strip so a follower's lower route cannot leave the fixture
                // and fall onto the underlying superflat world. No ascent support
                // or deck is added here.
                for(int x=0;x<=91;x++) for(int z=0;z<=14;z++) {
                    c.setBlockState(new BlockPos(x,0,z),Blocks.BEDROCK);
                    c.setBlockState(new BlockPos(x,1,z),Blocks.STONE);
                    if(x==0||x==91||z==0||z==14) for(int y=2;y<=4;y++) {
                        c.setBlockState(new BlockPos(x,y,z),Blocks.BEDROCK);
                    }
                }
                CrossedNomad.LOGGER.info("W12_FAR_STAIR_BUILDER_TOP tick={} builder={} player={}",tick,builder.getPos(),player.getPos());
            }
            if(builderUpper[0]<0&&tick>=480)c.throwGameTestException("stair builder failed top-out: prefix="+prefix+" actor="+builder.getPos()+" action="+builder.getTerrainDebugSummary());
            if(builderUpper[0]>=0 && released[0]<0 && player.getX()>=farX){
                for(var follower:List.of(a,b)){
                    c.assertTrue(follower.isOnGround() && follower.getBlockPos().getY()==upperY-7,"follower must begin on original floor");
                    Path local=CrossedNaturalPathProbe.findFreshPathTo(follower,localDeck,0);
                    Path distant=CrossedNaturalPathProbe.findFreshPathTo(follower,player,1);
                    boolean safe=local!=null && local.reachesTarget() && local.getEnd()!=null && local.getEnd().getBlockPos().equals(localDeck)
                            && CrossedNavigationHelper.isEntireTerrainSafePath(follower,local,follower.getMaximumPlannedDrop());
                    CrossedNomad.LOGGER.info("W12_FAR_STAIR_WITNESS tick={} actor={} player={} local={} far={} safe={}",tick,follower.getPos(),player.getPos(),describe(local),describe(distant),safe);
                    c.assertTrue(safe,"FIXTURE_INVALID: no complete safe vanilla path to actual upper deck");
                    c.assertTrue(distant==null || !distant.reachesTarget(),"FIXTURE_INVALID: live target is still inside native complete path horizon");
                    // Initialize the same empty budget at actual release, rather
                    // than leaving an old recovery timer from the builder phase.
                    follower.refreshBuildBlockBudget();emptyMaterial(follower);
                    follower.setAiDisabled(false);follower.setTarget(player);
                }
                released[0]=tick;
            }
            if(released[0]>=0){
                if(blockAfterAdoption){
                    if(blockedAt[0]<0){
                        Path first=a.getNavigation().getCurrentPath(), second=b.getNavigation().getCurrentPath();
                        if(isLocalTopOut(first,localDeck)&&isLocalTopOut(second,localDeck)){
                            // Both actual owned routes exist before changing live headroom.
                            blockedPaths[0]=first;blockedPaths[1]=second;blockedAt[0]=tick;
                            blockedRequests[0]=((CrossedNavigationRequest)a.getNavigation()).crossedNomad$getRequestRevision();
                            blockedRequests[1]=((CrossedNavigationRequest)b.getNavigation()).crossedNomad$getRequestRevision();
                            c.setBlockState(new BlockPos(5,8,12),Blocks.BEDROCK);
                            c.setBlockState(new BlockPos(5,9,12),Blocks.BEDROCK);
                            CrossedNomad.LOGGER.info("W12_FAR_STAIR_BLOCK tick={} first={} second={}",tick,describe(first),describe(second));
                        }
                        c.assertTrue(tick-released[0]<60||blockedAt[0]>=0,"both actual local routes must exist before obstruction");
                    }else if(tick-blockedAt[0]>=2){
                        c.assertTrue(a.getNavigation().getCurrentPath()!=blockedPaths[0]&&b.getNavigation().getCurrentPath()!=blockedPaths[1],
                                "live obstruction must revoke both exact local requests");
                        c.assertTrue(((CrossedNavigationRequest)a.getNavigation()).crossedNomad$getRequestRevision()!=blockedRequests[0]
                                        && ((CrossedNavigationRequest)b.getNavigation()).crossedNomad$getRequestRevision()!=blockedRequests[1],
                                "live obstruction must revoke both exact navigation request revisions");
                        c.assertTrue(!onDeck(a,upperY,wallX)&&!onDeck(b,upperY,wallX),"neither follower may cross blocked staircase");
                        if(tick-blockedAt[0]>=30){
                            c.assertTrue(prefix==6&&a.getBuildBlocksAvailable()==0&&b.getBuildBlocksAvailable()==0,"obstruction must not spend or add construction material");
                            CrossedNomad.LOGGER.info("W12_FAR_STAIR_BLOCK_RESULT blockedAt={} revoked=true noTopOut=true",blockedAt[0]);
                            for(var mob:actors)mob.discard();player.discard();c.complete();
                        }
                    }
                    return;
                }
                var followers=List.of(a,b);
                for(int i=0;i<followers.size();i++) {
                    var follower=followers.get(i);
                    c.assertTrue(follower.getY()>=upperY-7-.05D,"FIXTURE_INVALID: follower left supported floor: "+follower.getPos());
                    Path nav=follower.getNavigation().getCurrentPath();
                    if(!lowerAdmissionWitness[i] && nav!=null && !nav.reachesTarget() && nav.getEnd()!=null
                            && nav.getEnd().getBlockPos().getY()<upperY && follower.isOnGround()) {
                        Path local=CrossedNaturalPathProbe.findFreshPathTo(follower,localDeck,0);
                        if(local!=null && local.reachesTarget() && local.getEnd()!=null && local.getEnd().getBlockPos().equals(localDeck)
                                && CrossedNavigationHelper.isEntireTerrainSafePath(follower,local,follower.getMaximumPlannedDrop())) {
                            lowerAdmissionWitness[i]=true;
                            CrossedNomad.LOGGER.info("W12_FAR_STAIR_LOWER_ADMISSION tick={} uuid={} actor={} player={} local={} actualNav={} route={}",tick,follower.getUuid(),follower.getPos(),player.getPos(),describe(local),describe(nav),com.branrod.crossednomad.util.CrossedTerrainCoordinator.getSharedRouteDebugSummary(follower,player.getBlockPos(),player.getUuid()));
                        }
                    }
                }
                if(tick%20==0){
                    for(var follower:List.of(a,b)){
                        Path local=CrossedNaturalPathProbe.findFreshPathTo(follower,localDeck,0);
                        Path far=CrossedNaturalPathProbe.findFreshPathTo(follower,player,1);
                        CrossedNomad.LOGGER.info("W12_FAR_STAIR_TRACE tick={} uuid={} actor={} target={} local={} far={} nav={} goal={} route={}",tick,follower.getUuid(),follower.getPos(),player.getPos(),describe(local),describe(far),describe(follower.getNavigation().getCurrentPath()),follower.getTraversalGoal().getDebugStateKey(),com.branrod.crossednomad.util.CrossedTerrainCoordinator.getSharedRouteDebugSummary(follower,player.getBlockPos(),player.getUuid()));
                    }
                }
                c.assertTrue(a.getBuildBlocksAvailable()==0&&b.getBuildBlocksAvailable()==0,"followers must remain material-empty");
                c.assertTrue(prefix==6,"followers must use existing staircase without construction");
                if(aUpper[0]<0&&onDeck(a,upperY,wallX))aUpper[0]=tick;
                if(bUpper[0]<0&&onDeck(b,upperY,wallX))bUpper[0]=tick;
                if(aUpper[0]>=0&&bUpper[0]>=0){
                    c.assertTrue(playerTravel[0]>=5,"runner must physically move during pursuit");
                    CrossedNomad.LOGGER.info("P43_STAIR_PASS builder={} followers={},{} supportCount={} travel={}",builderUpper[0],aUpper[0],bUpper[0],prefix,playerTravel[0]);
                    for(var mob:actors)mob.discard();player.discard();c.complete();
                }
                if(tick-released[0]>=400){
                    c.assertTrue((aUpper[0]<0&&lowerAdmissionWitness[0])||(bUpper[0]<0&&lowerAdmissionWitness[1]),"FIXTURE_INVALID: no stuck follower with observed lower-path admission while a complete safe local upper path existed");
                    c.throwGameTestException("W12_FAR_STAIR_REUSE_RED: material-empty followers failed actual completed staircase reuse after qualified distant release: "+a.getPos()+" / "+b.getPos()+" player="+player.getPos()+" upperTicks="+aUpper[0]+","+bUpper[0]);
                }
            }
        });
    }
    private static String describe(Path p){return p==null?"null":"nodes="+p.getLength()+" index="+p.getCurrentNodeIndex()+" reaches="+p.reachesTarget()+" end="+(p.getEnd()==null?"none":p.getEnd().getBlockPos());}
    private static boolean isLocalTopOut(Path path,BlockPos entry){return path!=null&&!path.isFinished()&&path.reachesTarget()&&path.getEnd()!=null&&entry.equals(path.getEnd().getBlockPos());}
    private static boolean onDeck(NamedCrewCrossedEntity mob,int y,int x){return mob.isOnGround()&&mob.getBlockPos().getY()>=y&&mob.getBlockPos().getX()>=x;}
    private static void emptyMaterial(NamedCrewCrossedEntity mob){while(mob.consumeBuildBlock()){} }
    private static NamedCrewCrossedEntity spawn(TestContext c,BlockPos p,PlayerEntity player){
        var mob=c.spawnEntity(ModEntities.NAMED_CREW_CROSSED,p);
        GameTestEntityAccess.restoreDefaultGoals(mob);GameTestEntityAccess.clearTargetGoals(mob);
        mob.refreshPositionAndAngles(c.getAbsolute(new Vec3d(p.getX()+.5,p.getY(),p.getZ()+.5)),-90,0);
        mob.setPersistent();mob.setOnGround(true);mob.refreshBuildBlockBudget();mob.setTarget(player);return mob;
    }
}
