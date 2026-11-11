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
import java.util.List;
import java.util.UUID;

/** Real pursuit creates the stair; no injected plan or placed supports in the fixture. */
public final class NamedCrewReusableStaircaseGameTests implements FabricGameTest {
    private static final String ARENA = "crossed_nomad_gametest:large_empty";

    @GameTest(templateName = ARENA, batchId = "p43_reusable_staircase_builder_followers", tickLimit = 940, required = true)
    public void namedBuildsSevenRiseStaircaseAndOriginalFollowersReuseIt(TestContext c) {
        for (int x=1;x<=30;x++) for (int z=2;z<=13;z++) {
            c.setBlockState(new BlockPos(x,0,z),Blocks.BEDROCK);
            c.setBlockState(new BlockPos(x,1,z),Blocks.STONE);
        }
        for (int x=6;x<=30;x++) for(int z=6;z<=13;z++) for(int y=2;y<=8;y++) {
            c.setBlockState(new BlockPos(x,y,z),Blocks.BEDROCK);
        }
        PlayerEntity player=c.createMockPlayer(GameMode.SURVIVAL);
        player.refreshPositionAndAngles(c.getAbsolute(new Vec3d(20.5,9,12.5)),0,0);
        player.setInvulnerable(true);player.setOnGround(true);
        NamedCrewCrossedEntity builder=spawn(c,new BlockPos(5,2,6),player);
        builder.addCommandTag("crossed_nomad.terrain_debug");
        builder.addCommandTag("crossed_nomad.ground_pursuit_debug");
        builder.getTraversalGoal().p43EnableGameTestEvents();
        NamedCrewCrossedEntity a=spawn(c,new BlockPos(3,2,6),player), b=spawn(c,new BlockPos(2,2,5),player);
        // Isolate route generation from the separately investigated crowd-body issue.
        // The same original followers are later released onto the real completed world.
        for (var follower:List.of(a,b)) { follower.setAiDisabled(true); emptyMaterial(follower); }
        UUID[] original={builder.getUuid(),a.getUuid(),b.getUuid()};
        int initialMaterial=builder.getBuildBlocksAvailable();
        int upperY=c.getAbsolutePos(new BlockPos(6,9,12)).getY(), wallX=c.getAbsolutePos(new BlockPos(6,9,12)).getX();
        int[] committed={0}, builderUpper={-1}, aUpper={-1}, bUpper={-1};
        boolean[] landed=new boolean[6];
        Vec3d[] previous={builder.getPos(),a.getPos(),b.getPos()};
        double[] playerTravel={0};Vec3d[] lastPlayer={player.getPos()};
        c.runAtEveryTick(()->{
            int tick=(int)c.getTick();
            player.move(MovementType.SELF,new Vec3d(tick%100<50?.055:-.055,-.08,0));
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
            for(var event:builder.getTraversalGoal().p43DrainGameTestEvents()){
                if(tick<=160)CrossedNomad.LOGGER.info("P43_STAIR_EVENT tick={} event={}",tick,event);
            }
            if(tick>=18&&tick<=160){
                var path=builder.getNavigation().getCurrentPath();
                CrossedNomad.LOGGER.info("P43_STAIR_DETAIL tick={} actor={} block={} ground={} velocity={} landed={} path={} action={}",
                        tick,builder.getPos(),builder.getBlockPos(),builder.isOnGround(),builder.getVelocity(),java.util.Arrays.toString(landed),
                        path==null?"none":path.getTarget()+"/"+path.getEnd()+"/"+path.getCurrentNodeIndex()+"/"+path.reachesTarget(),builder.getTerrainDebugSummary());
            }
            if(builderUpper[0]<0&&onDeck(builder,upperY,wallX)){
                c.assertTrue(prefix==6&&landed[5],"builder reached deck without six real stair touchdowns");
                c.assertTrue(builder.getBuildBlocksAvailable()==initialMaterial-6,"six supports must consume six materials");
                builderUpper[0]=tick;
                for(var follower:List.of(a,b)){emptyMaterial(follower);follower.setAiDisabled(false);follower.setTarget(player);}
            }
            if(builderUpper[0]<0&&tick>=480)c.throwGameTestException("stair builder failed top-out: prefix="+prefix+" actor="+builder.getPos()+" action="+builder.getTerrainDebugSummary());
            if(builderUpper[0]>=0){
                c.assertTrue(a.getBuildBlocksAvailable()==0&&b.getBuildBlocksAvailable()==0,"followers must remain material-empty");
                c.assertTrue(prefix==6,"followers must use existing staircase without construction");
                if(aUpper[0]<0&&onDeck(a,upperY,wallX))aUpper[0]=tick;
                if(bUpper[0]<0&&onDeck(b,upperY,wallX))bUpper[0]=tick;
                if(aUpper[0]>=0&&bUpper[0]>=0){
                    c.assertTrue(playerTravel[0]>=5,"runner must physically move during pursuit");
                    CrossedNomad.LOGGER.info("P43_STAIR_PASS builder={} followers={},{} supportCount={} travel={}",builderUpper[0],aUpper[0],bUpper[0],prefix,playerTravel[0]);
                    for(var mob:actors)mob.discard();player.discard();c.complete();
                }
                if(tick-builderUpper[0]>=400)c.throwGameTestException("material-empty followers failed staircase reuse: "+a.getPos()+" / "+b.getPos());
            }
        });
    }
    private static boolean onDeck(NamedCrewCrossedEntity mob,int y,int x){return mob.isOnGround()&&mob.getBlockPos().getY()>=y&&mob.getBlockPos().getX()>=x;}
    private static void emptyMaterial(NamedCrewCrossedEntity mob){while(mob.consumeBuildBlock()){} }
    private static NamedCrewCrossedEntity spawn(TestContext c,BlockPos p,PlayerEntity player){
        var mob=c.spawnEntity(ModEntities.NAMED_CREW_CROSSED,p);
        GameTestEntityAccess.restoreDefaultGoals(mob);GameTestEntityAccess.clearTargetGoals(mob);
        mob.refreshPositionAndAngles(c.getAbsolute(new Vec3d(p.getX()+.5,p.getY(),p.getZ()+.5)),-90,0);
        mob.setPersistent();mob.setOnGround(true);mob.refreshBuildBlockBudget();mob.setTarget(player);return mob;
    }
}
