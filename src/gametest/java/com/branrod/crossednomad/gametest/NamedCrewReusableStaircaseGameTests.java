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
    @GameTest(templateName = ARENA, batchId = "p43_reusable_staircase_distant_runner", tickLimit = 160, required = true)
    public void namedRetainsFirstCertifiedStepWhileDistantRunnerMoves(TestContext c) {
        for (int x=1;x<=30;x++) for (int z=2;z<=13;z++) {
            c.setBlockState(new BlockPos(x,0,z),Blocks.BEDROCK);
            c.setBlockState(new BlockPos(x,1,z),Blocks.STONE);
        }
        for (int x=6;x<=30;x++) for(int z=6;z<=13;z++) for(int y=2;y<=8;y++) {
            c.setBlockState(new BlockPos(x,y,z),Blocks.BEDROCK);
        }
        PlayerEntity player=c.createMockPlayer(GameMode.SURVIVAL);
        player.refreshPositionAndAngles(c.getAbsolute(new Vec3d(20.02,9,12.5)),0,0);
        player.setInvulnerable(true);player.setOnGround(true);
        NamedCrewCrossedEntity builder=spawn(c,new BlockPos(5,2,6),player);
        UUID identity=builder.getUuid();
        BlockPos first=c.getAbsolutePos(new BlockPos(5,2,7));
        int initialMaterial=builder.getBuildBlocksAvailable();
        int[] reservedAt={-1};
        BlockPos[] originalTarget={null};
        Vec3d[] previous={builder.getPos()};
        builder.addCommandTag("crossed_nomad.terrain_debug");
        c.runAtEveryTick(()->{
            int tick=(int)c.getTick();
            String state=builder.getTraversalGoal().getDebugStateKey();
            c.assertTrue(builder.isAlive()&&builder.getUuid().equals(identity)&&builder.getTarget()==player,
                    "original actor/target identity changed");
            c.assertTrue(builder.getPos().distanceTo(previous[0])<=1.15D,
                    "nonphysical actor displacement: "+builder.getPos());
            previous[0]=builder.getPos();
            if(reservedAt[0]<0&&state.contains("action=PLACE_STEP:"+first)
                    &&state.contains("routeReserved=true")){
                reservedAt[0]=tick;
                originalTarget[0]=player.getBlockPos();
                CrossedNomad.LOGGER.info("P43_STAIR_RUNNER_RESERVED tick={} player={} {}",tick,player.getPos(),state);
            }
            if(reservedAt[0]>=0){
                if(tick-reservedAt[0]<12) player.move(MovementType.SELF,new Vec3d(-.36,-.08,0));
                boolean built=c.getWorld().getBlockState(first).isOf(Blocks.COBBLESTONE);
                double drift=player.getBlockPos().getSquaredDistance(originalTarget[0]);
                if(!built&&drift>=4&&state.contains("action=none")&&state.contains("cancel=objective-changed-or-target-drift")){
                    c.throwGameTestException("distant runner invalidated exact reserved stair at tick "+tick
                            +" driftSquared="+drift+" actor="+builder.getPos()+" player="+player.getPos()+" "+state);
                }
                if(built&&builder.isOnGround()&&builder.getBlockPos().equals(first.up())){
                    c.assertTrue(drift>=4,"runner must move beyond generic construction drift");
                    c.assertTrue(builder.getBuildBlocksAvailable()==initialMaterial-1,"exact first paid step");
                    CrossedNomad.LOGGER.info("P43_STAIR_RUNNER_PASS tick={} reservedAt={} driftSquared={}",tick,reservedAt[0],drift);
                    builder.discard();player.discard();c.complete();
                }
                if(tick-reservedAt[0]>=100)c.throwGameTestException("reserved first step did not land: "+state);
            }else if(tick>=55)c.throwGameTestException("no autonomous exact first staircase reservation: "+state);
        });
    }
    @GameTest(templateName = ARENA, batchId = "p43_reusable_staircase_offcenter_floor", tickLimit = 160, required = true)
    public void namedCentersOnOriginalFloorBeforeFirstReusableStep(TestContext c) {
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
        builder.refreshPositionAndAngles(c.getAbsolute(new Vec3d(5.5,2,6.85)),-90,0);
        builder.setOnGround(true);builder.addCommandTag("crossed_nomad.terrain_debug");
        UUID identity=builder.getUuid();
        BlockPos source=c.getAbsolutePos(new BlockPos(5,2,6));
        BlockPos first=c.getAbsolutePos(new BlockPos(5,2,7));
        net.minecraft.util.math.Box placement=new net.minecraft.util.math.Box(first);
        c.assertTrue(builder.getBoundingBox().intersects(placement),"fixture starts with builder-only overlap");
        c.assertTrue(!builder.getBoundingBox().offset(0,0,-.35).intersects(placement),"centered source clears first support");
        c.assertTrue(!c.getWorld().getBlockCollisions(builder,builder.getBoundingBox().offset(0,0,-.35).contract(.015)).iterator().hasNext(),"centered source is physically clear");
        int initialMaterial=builder.getBuildBlocksAvailable();
        Vec3d[] previous={builder.getPos()};
        c.runAtEveryTick(()->{
            int tick=(int)c.getTick();
            String state=builder.getTraversalGoal().getDebugStateKey();
            c.assertTrue(builder.isAlive()&&builder.getUuid().equals(identity)&&builder.getTarget()==player,"original actor/target identity changed");
            c.assertTrue(builder.getPos().distanceTo(previous[0])<=1.15D,"nonphysical actor displacement");
            previous[0]=builder.getPos();
            if(tick%5==0)CrossedNomad.LOGGER.info("P43_STAIR_OFFCENTER tick={} actor={} state={}",tick,builder.getPos(),state);
            if(c.getWorld().getBlockState(source).isOf(Blocks.COBBLESTONE))c.throwGameTestException("solitary pillar consumed original staircase entrance at tick "+tick+" actor="+builder.getPos()+" "+state);
            if(c.getWorld().getBlockState(first).isOf(Blocks.COBBLESTONE)&&builder.isOnGround()&&builder.getBlockPos().equals(first.up())){
                c.assertTrue(builder.getBuildBlocksAvailable()==initialMaterial-1,"exact first paid step from original floor");
                CrossedNomad.LOGGER.info("P43_STAIR_OFFCENTER_PASS tick={} actor={}",tick,builder.getPos());
                builder.discard();player.discard();c.complete();
            }
            if(tick>=100)c.throwGameTestException("no first reusable step from original floor actor="+builder.getPos()+" "+state);
        });
    }
    @GameTest(templateName = ARENA, batchId = "p43_reusable_staircase_other_body", tickLimit = 100, required = true)
    public void namedDoesNotPlaceFirstStairThroughAnotherBody(TestContext c) {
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
        builder.refreshPositionAndAngles(c.getAbsolute(new Vec3d(5.5,2,6.85)),-90,0);builder.setOnGround(true);
        NamedCrewCrossedEntity blocker=spawn(c,new BlockPos(5,2,7),player);
        blocker.refreshPositionAndAngles(c.getAbsolute(new Vec3d(5.5,2,7.75)),-90,0);
        blocker.setAiDisabled(true);emptyMaterial(blocker);blocker.setOnGround(true);
        UUID[] ids={builder.getUuid(),blocker.getUuid()};
        BlockPos first=c.getAbsolutePos(new BlockPos(5,2,7));
        net.minecraft.util.math.Box placement=new net.minecraft.util.math.Box(first);
        c.assertTrue(builder.getBoundingBox().intersects(placement)&&blocker.getBoundingBox().intersects(placement),"both real bodies initially intersect first support");
        int[] observed={0};
        c.runAtEveryTick(()->{
            int tick=(int)c.getTick();
            c.assertTrue(builder.isAlive()&&blocker.isAlive()&&builder.getUuid().equals(ids[0])&&blocker.getUuid().equals(ids[1]),"original actor identity changed");
            c.assertTrue(blocker.getBoundingBox().intersects(placement),"blocker left the placement witness");
            c.assertTrue(c.getWorld().getBlockState(first).isAir(),"placement intersected another real Named body");
            String state=builder.getTraversalGoal().getDebugStateKey();
            c.assertTrue(!state.contains("action=PLACE_STEP:"+first),"reserved a first support through another real Named body");
            if(state.contains("probe=FAILED"))observed[0]++;
            if(tick>=35){
                c.assertTrue(observed[0]>=10,"builder never attempted actual failed pursuit");
                CrossedNomad.LOGGER.info("P43_STAIR_OTHER_BODY_PASS failedTicks={} blocker={} state={}",observed[0],blocker.getPos(),state);
                builder.discard();blocker.discard();player.discard();c.complete();
            }
        });
    }
    @GameTest(templateName = ARENA, batchId = "p43_reusable_staircase_alternate_source", tickLimit = 180, required = true)
    public void namedUsesAdjacentOriginalFloorSourceWhenSecondSupportOccupied(TestContext c) {
        for (int x=1;x<=30;x++) for (int z=2;z<=15;z++) {
            c.setBlockState(new BlockPos(x,0,z),Blocks.BEDROCK);
            c.setBlockState(new BlockPos(x,1,z),Blocks.STONE);
        }
        for (int x=6;x<=30;x++) for(int z=6;z<=14;z++) for(int y=2;y<=8;y++) {
            c.setBlockState(new BlockPos(x,y,z),Blocks.BEDROCK);
        }
        PlayerEntity player=c.createMockPlayer(GameMode.SURVIVAL);
        player.refreshPositionAndAngles(c.getAbsolute(new Vec3d(20.5,9,13.5)),0,0);
        player.setInvulnerable(true);player.setOnGround(true);
        NamedCrewCrossedEntity builder=spawn(c,new BlockPos(5,2,7),player);
        builder.addCommandTag("crossed_nomad.terrain_debug");
        NamedCrewCrossedEntity blocker=spawn(c,new BlockPos(5,2,9),player);
        blocker.setAiDisabled(true);emptyMaterial(blocker);blocker.setOnGround(true);
        UUID[] ids={builder.getUuid(),blocker.getUuid()};
        BlockPos original=c.getAbsolutePos(new BlockPos(5,2,7));
        BlockPos alternate=c.getAbsolutePos(new BlockPos(5,2,6));
        BlockPos directFirst=c.getAbsolutePos(new BlockPos(5,2,8));
        BlockPos directSecond=c.getAbsolutePos(new BlockPos(5,3,9));
        net.minecraft.util.math.Box blocked=new net.minecraft.util.math.Box(directSecond);
        c.assertTrue(blocker.getBoundingBox().intersects(blocked),"real Named blocks direct second support");
        c.assertTrue(!blocker.getBoundingBox().intersects(new net.minecraft.util.math.Box(directFirst)),"direct first support clear");
        c.assertTrue(!c.getWorld().getBlockCollisions(builder,builder.getBoundingBox().contract(.015).stretch(0,0,-1)).iterator().hasNext(),"physical adjacent floor approach clear");
        for(int i=0;i<6;i++){
            BlockPos support=alternate.add(0,i,i+1);
            c.assertTrue(c.getWorld().getBlockState(support).isAir()&&!blocker.getBoundingBox().intersects(new net.minecraft.util.math.Box(support)),"shifted stair support clear "+i);
        }
        int initialMaterial=builder.getBuildBlocksAvailable();
        int[] arrivedAt={-1};
        Vec3d[] previous={builder.getPos()};
        c.runAtEveryTick(()->{
            int tick=(int)c.getTick();
            String state=builder.getTraversalGoal().getDebugStateKey();
            c.assertTrue(builder.isAlive()&&blocker.isAlive()&&builder.getUuid().equals(ids[0])&&blocker.getUuid().equals(ids[1])&&builder.getTarget()==player,"original actor/target identity changed");
            c.assertTrue(builder.getPos().distanceTo(previous[0])<=1.15D,"nonphysical builder displacement");
            previous[0]=builder.getPos();
            c.assertTrue(blocker.getBoundingBox().intersects(blocked),"blocker left direct second support");
            if(tick%5==0)CrossedNomad.LOGGER.info("P43_STAIR_ALTERNATE tick={} actor={} blocker={} state={}",tick,builder.getPos(),blocker.getPos(),state);
            if(builder.isOnGround()&&builder.getBlockPos().equals(alternate)&&Math.abs(builder.getY()-alternate.getY())<.05&&arrivedAt[0]<0){
                arrivedAt[0]=tick;CrossedNomad.LOGGER.info("P43_STAIR_ALTERNATE_ARRIVAL tick={} actor={}",tick,builder.getPos());
            }
            if(c.getWorld().getBlockState(original).isOf(Blocks.COBBLESTONE)){
                if(arrivedAt[0]<0)c.throwGameTestException("solitary pillar consumed original floor before safe alternate approach at tick "+tick+" actor="+builder.getPos()+" "+state);
                if(builder.isOnGround()&&builder.getBlockPos().equals(original.up())){
                    c.assertTrue(builder.getBuildBlocksAvailable()==initialMaterial-1,"exact first paid step from alternate source");
                    c.assertTrue(c.getWorld().getBlockState(alternate).isAir(),"alternate floor source remained unbuilt");
                    CrossedNomad.LOGGER.info("P43_STAIR_ALTERNATE_PASS tick={} sourceArrival={} actor={}",tick,arrivedAt[0],builder.getPos());
                    builder.discard();blocker.discard();player.discard();c.complete();
                }
            }
            if(tick>=120)c.throwGameTestException("no safe original-floor alternate staircase step: "+state);
        });
    }
    @GameTest(templateName = ARENA, batchId = "p43_reusable_staircase_source_recertification", tickLimit = 100, required = true)
    public void namedRechecksShiftedStairAfterOtherBodyMovesIntoItsSecondSupport(TestContext c) {
        for (int x=1;x<=30;x++) for (int z=2;z<=15;z++) {
            c.setBlockState(new BlockPos(x,0,z),Blocks.BEDROCK);
            c.setBlockState(new BlockPos(x,1,z),Blocks.STONE);
        }
        for (int x=6;x<=30;x++) for(int z=6;z<=14;z++) for(int y=2;y<=8;y++) {
            c.setBlockState(new BlockPos(x,y,z),Blocks.BEDROCK);
        }
        PlayerEntity player=c.createMockPlayer(GameMode.SURVIVAL);
        player.refreshPositionAndAngles(c.getAbsolute(new Vec3d(20.5,9,13.5)),0,0);
        player.setInvulnerable(true);player.setOnGround(true);
        NamedCrewCrossedEntity builder=spawn(c,new BlockPos(5,2,7),player);
        NamedCrewCrossedEntity blocker=spawn(c,new BlockPos(5,2,9),player);
        blocker.setAiDisabled(true);emptyMaterial(blocker);
        UUID[] identities={builder.getUuid(),blocker.getUuid()};
        BlockPos original=c.getAbsolutePos(new BlockPos(5,2,7));
        BlockPos alternate=c.getAbsolutePos(new BlockPos(5,2,6));
        var directSecond=new net.minecraft.util.math.Box(c.getAbsolutePos(new BlockPos(5,3,9)));
        var shiftedSecond=new net.minecraft.util.math.Box(c.getAbsolutePos(new BlockPos(5,3,8)));
        c.assertTrue(blocker.getBoundingBox().intersects(directSecond)
                && !blocker.getBoundingBox().intersects(shiftedSecond),"initial obstruction belongs only to direct second support");
        int material=builder.getBuildBlocksAvailable();
        int[] reservedAt={-1};
        Vec3d[] previous={builder.getPos()};
        c.runAtEveryTick(()->{
            int tick=(int)c.getTick();
            String state=builder.getTraversalGoal().getDebugStateKey();
            c.assertTrue(builder.getUuid().equals(identities[0])&&blocker.getUuid().equals(identities[1])
                    && builder.getTarget()==player&&builder.isAlive()&&blocker.isAlive(),"original live identities");
            c.assertTrue(builder.getPos().distanceTo(previous[0])<=1.15,"physical builder motion");
            previous[0]=builder.getPos();
            if(reservedAt[0]<0&&state.contains("action=PLACE_STEP:"+original)
                    &&state.contains("source="+alternate)&&state.contains("routeReserved=true")){
                c.assertTrue(!builder.getBlockPos().equals(alternate),"reservation precedes source arrival");
                reservedAt[0]=tick;
                // A real other body moves through collision-checked vanilla movement.
                // No terrain changes, target replacement or plan injection.
                Vec3d before=blocker.getPos();
                blocker.move(MovementType.SELF,new Vec3d(0,0,-.4));
                c.assertTrue(blocker.getPos().distanceTo(before)<=.401
                        &&blocker.getBoundingBox().intersects(shiftedSecond),"other body physically enters shifted support");
            }
            if(reservedAt[0]>=0){
                c.assertTrue(blocker.getBoundingBox().intersects(shiftedSecond),"live obstruction remains");
                c.assertTrue(c.getWorld().getBlockState(original).isAir()
                        &&builder.getBuildBlocksAvailable()==material,"no stale-certified mutation or payment");
                if(state.contains("cancel=front-wall-source-recertification-failed")){
                    c.assertTrue(builder.isOnGround()&&builder.getBlockPos().equals(alternate),"actual source reached before recheck");
                    c.assertTrue(state.contains("constructionStarts=0"),"exact construction never started");
                    CrossedNomad.LOGGER.info("P43_STAIR_SOURCE_RECERT_NEGATIVE_PASS tick={} reservedAt={} actor={} blocker={}",
                            tick,reservedAt[0],builder.getPos(),blocker.getPos());
                    builder.discard();blocker.discard();player.discard();c.complete();
                }
            }
            if(tick>=70)c.throwGameTestException("no live source recertification rejection: "+state);
        });
    }
    /**
     * Focus the actual completed-stair recertification call on a live paid
     * landing. A three-rise wall leaves one missing rise after the first
     * support, so reversing the runner can make the opposite side win while
     * the original side still has a complete crown proof. The fixture checks
     * both competing proofs before asserting the production selector.
     */
    @GameTest(templateName = ARENA, batchId = "p43_paid_stair_pinned_recertification",
            tickLimit = 180, required = true)
    public void namedRecertifiesPaidStairInsteadOfCompetingReversedSide(TestContext c) {
        for (int x = 1; x <= 30; x++) for (int z = 2; z <= 13; z++) {
            c.setBlockState(new BlockPos(x, 0, z), Blocks.BEDROCK);
            c.setBlockState(new BlockPos(x, 1, z), Blocks.STONE);
            for (int y = 2; y <= 8; y++) c.setBlockState(new BlockPos(x, y, z), Blocks.AIR);
        }
        for (int x = 6; x <= 30; x++) for (int z = 5; z <= 13; z++)
            for (int y = 2; y <= 4; y++) c.setBlockState(new BlockPos(x, y, z), Blocks.BEDROCK);

        PlayerEntity player = c.createMockPlayer(GameMode.SURVIVAL);
        player.refreshPositionAndAngles(c.getAbsolute(new Vec3d(20.5, 5, 8.05)), 0, 0);
        player.setInvulnerable(true);
        player.setOnGround(true);
        NamedCrewCrossedEntity builder = spawn(c, new BlockPos(5, 2, 6), player);
        UUID identity = builder.getUuid();
        int material = builder.getBuildBlocksAvailable();
        BlockPos first = c.getAbsolutePos(new BlockPos(5, 2, 7));
        BlockPos retained = c.getAbsolutePos(new BlockPos(5, 3, 8));
        BlockPos reversed = c.getAbsolutePos(new BlockPos(5, 3, 6));
        BlockPos targetAfter = c.getAbsolutePos(new BlockPos(20, 5, 6));
        Vec3d[] previous = {builder.getPos()};
        Vec3d[] lastPlayer = {player.getPos()};
        double[] travel = {0.0D};

        c.runAtEveryTick(() -> {
            int tick = (int) c.getTick();
            var goal = builder.getTraversalGoal();
            c.assertTrue(builder.isAlive() && builder.getUuid().equals(identity)
                    && builder.getTarget() == player && player.isAlive(),
                    "original live actor and target must remain intact");
            c.assertTrue(builder.getPos().distanceTo(previous[0]) <= 1.15D,
                    "nonphysical builder displacement");
            c.assertTrue(!c.getWorld().getBlockCollisions(builder,
                    builder.getBoundingBox().contract(.015D)).iterator().hasNext(),
                    "builder cannot intersect terrain");
            previous[0] = builder.getPos();

            // The original first step must be chosen and paid by ordinary AI.
            // Only then move the same player across the retained side.
            if (c.getWorld().getBlockState(first).isOf(Blocks.COBBLESTONE)
                    && !player.getBlockPos().equals(targetAfter)) {
                player.move(MovementType.SELF, new Vec3d(0, -.08D, -.55D));
                travel[0] += player.getPos().distanceTo(lastPlayer[0]);
                lastPlayer[0] = player.getPos();
            }
            c.assertTrue(player.isOnGround(), "runner must remain on the solid crown");
            c.assertTrue(c.getWorld().getBlockState(retained).isAir()
                    && c.getWorld().getBlockState(reversed).isAir(),
                    "fixture must inspect recertification before either second support is placed");

            Object witness = readStairFixtureField(goal, "frontWallStair");
            if (witness != null && Boolean.TRUE.equals(callStairFixtureMethod(witness, "completed"))
                    && builder.isOnGround() && builder.getBlockPos().equals(first.up())
                    && player.getBlockPos().equals(targetAfter)) {
                c.assertTrue(travel[0] >= 1.0D && builder.getBuildBlocksAvailable() == material - 1
                        && c.getWorld().getBlockState(first).isOf(Blocks.COBBLESTONE),
                        "real first support payment and physical runner drift are required");
                var original = (com.branrod.crossednomad.entity.ai.TraversalObjective)
                        callStairFixtureMethod(witness, "objective");
                var face = (net.minecraft.util.math.Direction) callStairFixtureMethod(witness, "face");
                var side = (net.minecraft.util.math.Direction) callStairFixtureMethod(witness, "side");
                var detour = (BlockPos) callStairFixtureMethod(witness, "detourEnd");
                c.assertTrue(face == net.minecraft.util.math.Direction.EAST
                        && side == net.minecraft.util.math.Direction.SOUTH,
                        "fixture must retain the original southward paid certificate");
                var next = new com.branrod.crossednomad.entity.ai.TraversalObjective(
                        original.kind(), original.token(), original.dimension(), player.getBlockPos(),
                        player, original.speed(), original.arrivalDistanceSquared(),
                        original.destructiveEntryAllowed(), original.advisoryActionPos());

                // Read-only geometric controls. Do not submit these plans to the
                // scheduler or executor; the actual recertification below uses
                // its original admission and failure ledger.
                Object free = inspectStairFixtureCertificate(builder, next, detour, null, null);
                Object pinned = inspectStairFixtureCertificate(builder, next, detour, face, side);
                c.assertTrue(reversed.equals(firstStairFixtureMutation(free)),
                        "fixture invalid: ordinary selection must prefer the reversed side");
                c.assertTrue(retained.equals(firstStairFixtureMutation(pinned)),
                        "fixture invalid: retained side must still pass live full crown proof");
                CrossedNomad.LOGGER.info("P43_PINNED_STAIR_COMPETING_PROOFS tick={} paid={} unpinned={} pinned={}",
                        tick, first, reversed, retained);

                // Test-source reflection invokes the actual selector without
                // injecting a witness, changing terrain, or executing a plan.
                Object selected = callStairFixtureMethod(goal, "selectFrontWallPreference",
                        new Class<?>[]{net.minecraft.server.world.ServerWorld.class,
                                com.branrod.crossednomad.entity.ai.TraversalObjective.class, BlockPos.class,
                                long.class, boolean.class},
                        c.getWorld(), next, detour, c.getWorld().getTime(), true);
                c.assertTrue(retained.equals(firstStairFixtureMutation(selected)),
                        "P43_PINNED_STAIR_RED: actual recertification discarded a still-valid paid side");
                c.assertTrue(builder.getBuildBlocksAvailable() == material - 1
                        && c.getWorld().getBlockState(retained).isAir(),
                        "recertification alone must not pay or mutate");
                builder.discard();
                player.discard();
                c.complete();
            }
            if (tick >= 155) c.throwGameTestException("fixture never reached grounded paid witness with reversed runner: "
                    + builder.getPos() + " player=" + player.getPos() + " " + goal.getDebugStateKey());
        });
    }

    /** A seven-rise shared stair must remain eligible at its first real paid landing
     * when the live runner's lateral progress is below the fresh-stair ranking gate. */
    @GameTest(templateName = ARENA, batchId = "p43_paid_stair_seven_rise_lateral_continuation",
            tickLimit = 240, required = true)
    public void namedRecertifiesSevenRiseSharedStairAfterMovingRunnerLateralDrift(TestContext c) {
        for (int x = 1; x <= 30; x++) for (int z = 2; z <= 13; z++) {
            c.setBlockState(new BlockPos(x, 0, z), Blocks.BEDROCK);
            c.setBlockState(new BlockPos(x, 1, z), Blocks.STONE);
            for (int y = 2; y <= 12; y++) c.setBlockState(new BlockPos(x, y, z), Blocks.AIR);
        }
        for (int x = 6; x <= 30; x++) for (int z = 6; z <= 13; z++)
            for (int y = 2; y <= 8; y++) c.setBlockState(new BlockPos(x, y, z), Blocks.BEDROCK);

        PlayerEntity player = c.createMockPlayer(GameMode.SURVIVAL);
        player.refreshPositionAndAngles(c.getAbsolute(new Vec3d(20.5, 9, 9.05)), 0, 0);
        player.setInvulnerable(true);
        player.setOnGround(true);
        NamedCrewCrossedEntity builder = spawn(c, new BlockPos(5, 2, 6), player);
        NamedCrewCrossedEntity follower = spawn(c, new BlockPos(3, 2, 6), player);
        // As in the existing seven-rise fixture, isolate proof from crowd-body
        // collisions while keeping a real, nearby, same-player co-pursuer.
        follower.setAiDisabled(true);
        emptyMaterial(follower);
        UUID builderId = builder.getUuid(), followerId = follower.getUuid();
        int material = builder.getBuildBlocksAvailable();
        BlockPos first = c.getAbsolutePos(new BlockPos(5, 2, 7));
        BlockPos second = c.getAbsolutePos(new BlockPos(5, 3, 8));
        BlockPos initialTarget = player.getBlockPos().toImmutable();
        BlockPos targetAfter = c.getAbsolutePos(new BlockPos(20, 9, 8));
        Vec3d[] previous = {builder.getPos(), player.getPos()};
        boolean[] moved = {false};
        c.runAtEveryTick(() -> {
            int tick = (int) c.getTick();
            var goal = builder.getTraversalGoal();
            c.assertTrue(builder.isAlive() && builder.getUuid().equals(builderId)
                    && follower.isAlive() && follower.getUuid().equals(followerId)
                    && builder.getTarget() == player && follower.getTarget() == player
                    && player.isAlive(), "original actor and target identities changed");
            c.assertTrue(builder.getPos().distanceTo(previous[0]) <= 1.15D,
                    "nonphysical builder displacement");
            c.assertTrue(!c.getWorld().getBlockCollisions(builder,
                    builder.getBoundingBox().contract(.015D)).iterator().hasNext(),
                    "builder intersects terrain");
            previous[0] = builder.getPos();
            boolean paid = c.getWorld().getBlockState(first).isOf(Blocks.COBBLESTONE);
            if (paid && !moved[0]) {
                // Only after a real debit, move the SAME grounded runner one
                // cell across the crown. The pending/landing action is physical.
                player.move(MovementType.SELF, new Vec3d(0, -.08D, -.55D));
                c.assertTrue(player.getBlockPos().equals(targetAfter)
                        && player.getPos().distanceTo(previous[1]) >= .5D
                        && player.getPos().distanceTo(previous[1]) <= .6D,
                        "fixture requires a real bounded runner movement");
                moved[0] = true;
            }
            previous[1] = player.getPos();
            c.assertTrue(player.isOnGround(), "runner left the solid crown");
            if (tick % 5 == 0) CrossedNomad.LOGGER.info(
                    "P43_STAIR_SEVEN_CONT_TRACE tick={} actor={} target={} paid={} state={}",
                    tick, builder.getPos(), player.getPos(), paid, goal.getDebugStateKey());

            Object witness = readStairFixtureField(goal, "frontWallStair");
            if (paid && moved[0] && witness != null
                    && Boolean.TRUE.equals(callStairFixtureMethod(witness, "completed"))
                    && builder.isOnGround() && builder.getBlockPos().equals(first.up())) {
                c.assertTrue(builder.getBuildBlocksAvailable() == material - 1
                        && c.getWorld().getBlockState(second).isAir(),
                        "fixture requires exactly one real paid rise before recertification");
                var original = (com.branrod.crossednomad.entity.ai.TraversalObjective)
                        callStairFixtureMethod(witness, "objective");
                var face = (net.minecraft.util.math.Direction) callStairFixtureMethod(witness, "face");
                var side = (net.minecraft.util.math.Direction) callStairFixtureMethod(witness, "side");
                var detour = (BlockPos) callStairFixtureMethod(witness, "detourEnd");
                c.assertTrue(original.position().equals(initialTarget)
                        && face == net.minecraft.util.math.Direction.EAST
                        && side == net.minecraft.util.math.Direction.SOUTH,
                        "fixture must retain its real initial shared staircase certificate");
                c.assertTrue(player.getBlockPos().getY() - builder.getBlockY() == 6
                        && player.getBlockPos().getZ() - builder.getBlockZ() == 1,
                        "five remaining rises must be below the fresh-stair lateral threshold of two");
                var next = new com.branrod.crossednomad.entity.ai.TraversalObjective(
                        original.kind(), original.token(), original.dimension(), player.getBlockPos(),
                        player, original.speed(), original.arrivalDistanceSquared(),
                        original.destructiveEntryAllowed(), original.advisoryActionPos());
                // This is the production pinned certificate owner, independently
                // of Goal probe/admission timing. No witness or plan is injected.
                Object pinned = inspectStairFixtureCertificate(builder, next, detour, face, side);
                CrossedNomad.LOGGER.info(
                        "P43_STAIR_SEVEN_CONT_PROOF tick={} first={} expectedNext={} selected={} runner={} detour={}",
                        tick, first, second, firstStairFixtureMutation(pinned), player.getPos(), detour);
                c.assertTrue(second.equals(firstStairFixtureMutation(pinned)),
                        "P43_STAIR_SEVEN_CONT_RED: pinned paid staircase rejected at first grounded rise");
                c.assertTrue(builder.getBuildBlocksAvailable() == material - 1
                        && c.getWorld().getBlockState(second).isAir(),
                        "read-only recertification must not mutate or spend material");
                builder.discard();
                follower.discard();
                player.discard();
                c.complete();
            }
            if (tick >= 200) c.throwGameTestException(
                    "P43_STAIR_SEVEN_CONT_FIXTURE_INVALID: no completed first paid landing: "
                    + builder.getPos() + " runner=" + player.getPos() + " " + goal.getDebugStateKey());
        });
    }

    /** Exercise ordinary Goal ticks after the same low-lateral paid landing.
     * The preceding focused certificate witness isolates the planner; this
     * test also requires the real executor to pay and land twice more. */
    @GameTest(templateName = ARENA, batchId = "p43_paid_stair_seven_rise_autonomous",
            tickLimit = 280, required = true)
    public void namedContinuesSevenRiseSharedStairThroughThirdPaidLanding(TestContext c) {
        for (int x = 1; x <= 30; x++) for (int z = 2; z <= 13; z++) {
            c.setBlockState(new BlockPos(x, 0, z), Blocks.BEDROCK);
            c.setBlockState(new BlockPos(x, 1, z), Blocks.STONE);
            for (int y = 2; y <= 12; y++) c.setBlockState(new BlockPos(x, y, z), Blocks.AIR);
        }
        for (int x = 6; x <= 30; x++) for (int z = 6; z <= 13; z++)
            for (int y = 2; y <= 8; y++) c.setBlockState(new BlockPos(x, y, z), Blocks.BEDROCK);

        PlayerEntity player = c.createMockPlayer(GameMode.SURVIVAL);
        player.refreshPositionAndAngles(c.getAbsolute(new Vec3d(20.5, 9, 9.05)), 0, 0);
        player.setInvulnerable(true);
        player.setOnGround(true);
        NamedCrewCrossedEntity builder = spawn(c, new BlockPos(5, 2, 6), player);
        NamedCrewCrossedEntity follower = spawn(c, new BlockPos(3, 2, 6), player);
        // Keep real co-pursuit demand without confounding the proof with a
        // second moving body. Only the original builder can pay for supports.
        follower.setAiDisabled(true);
        emptyMaterial(follower);
        UUID builderId = builder.getUuid(), followerId = follower.getUuid();
        int material = builder.getBuildBlocksAvailable();
        BlockPos targetAfter = c.getAbsolutePos(new BlockPos(20, 9, 8));
        BlockPos[] supports = new BlockPos[6];
        for (int i = 0; i < supports.length; i++)
            supports[i] = c.getAbsolutePos(new BlockPos(5, 2 + i, 7 + i));
        int[] placementAt = {-1, -1, -1, -1, -1, -1};
        int[] landedAt = {-1, -1, -1, -1, -1, -1};
        Vec3d[] previous = {builder.getPos(), player.getPos()};
        double[] travel = {0.0D};
        boolean[] moved = {false};
        c.runAtEveryTick(() -> {
            int tick = (int) c.getTick();
            var goal = builder.getTraversalGoal();
            c.assertTrue(builder.isAlive() && builder.getUuid().equals(builderId)
                    && follower.isAlive() && follower.getUuid().equals(followerId)
                    && builder.getTarget() == player && follower.getTarget() == player
                    && player.isAlive(), "original actor and target identities changed");
            c.assertTrue(builder.getPos().distanceTo(previous[0]) <= 1.15D,
                    "nonphysical builder displacement");
            c.assertTrue(!c.getWorld().getBlockCollisions(builder,
                    builder.getBoundingBox().contract(.015D)).iterator().hasNext(),
                    "builder intersects terrain");
            previous[0] = builder.getPos();

            if (c.getWorld().getBlockState(supports[0]).isOf(Blocks.COBBLESTONE)) {
                if (!moved[0]) {
                    player.move(MovementType.SELF, new Vec3d(0, -.08D, -.55D));
                    c.assertTrue(player.getBlockPos().equals(targetAfter)
                            && player.getPos().distanceTo(previous[1]) >= .5D
                            && player.getPos().distanceTo(previous[1]) <= .6D,
                            "fixture requires the real bounded lateral runner drift");
                    moved[0] = true;
                } else {
                    // Continue physical runner movement within the same crown
                    // cell to isolate lateral continuation from other Goal
                    // target-cell invalidation and admission policies.
                    double x = player.getX() - Vec3d.ofBottomCenter(targetAfter).x;
                    double motion = tick % 12 < 6 ? .035D : -.035D;
                    if (Math.abs(x + motion) > .35D) motion = -motion;
                    player.move(MovementType.SELF, new Vec3d(motion, -.08D, 0));
                    c.assertTrue(player.getBlockPos().equals(targetAfter),
                            "runner left the low-lateral crown cell");
                }
            }
            travel[0] += player.getPos().distanceTo(previous[1]);
            previous[1] = player.getPos();
            c.assertTrue(player.isOnGround(), "runner left the solid crown");
            int prefix = 0;
            for (int i = 0; i < supports.length; i++) {
                if (!c.getWorld().getBlockState(supports[i]).isOf(Blocks.COBBLESTONE)) continue;
                c.assertTrue(prefix == i, "support skipped its predecessor");
                prefix++;
                if (placementAt[i] < 0) {
                    placementAt[i] = tick;
                    c.assertTrue(i == 0 || landedAt[i - 1] >= 0,
                            "next support committed before previous physical touchdown");
                    CrossedNomad.LOGGER.info(
                            "P43_STAIR_AUTONOMOUS_PAY tick={} rise={} actor={} material={}",
                            tick, i + 1, builder.getPos(), builder.getBuildBlocksAvailable());
                }
                if (landedAt[i] < 0 && builder.isOnGround()
                        && builder.getBlockPos().equals(supports[i].up())) {
                    landedAt[i] = tick;
                    CrossedNomad.LOGGER.info(
                            "P43_STAIR_AUTONOMOUS_LAND tick={} rise={} actor={}",
                            tick, i + 1, builder.getPos());
                }
            }
            c.assertTrue(builder.getBuildBlocksAvailable() == material - prefix
                    && follower.getBuildBlocksAvailable() == 0,
                    "only ordered staircase supports may consume material");
            if (tick % 5 == 0) CrossedNomad.LOGGER.info(
                    "P43_STAIR_AUTONOMOUS_TRACE tick={} actor={} runner={} prefix={} state={}",
                    tick, builder.getPos(), player.getPos(), prefix, goal.getDebugStateKey());
            if (landedAt[2] >= 0) {
                c.assertTrue(moved[0] && travel[0] >= .5D && prefix == 3,
                        "three actual paid supports and moving runner required");
                CrossedNomad.LOGGER.info(
                        "P43_STAIR_AUTONOMOUS_PASS placements={},{},{} landings={},{},{} travel={}",
                        placementAt[0], placementAt[1], placementAt[2],
                        landedAt[0], landedAt[1], landedAt[2], travel[0]);
                builder.discard();
                follower.discard();
                player.discard();
                c.complete();
            }
            if (tick >= 240) c.throwGameTestException(
                    "P43_STAIR_AUTONOMOUS_RED: prefix=" + prefix + " actor="
                    + builder.getPos() + " runner=" + player.getPos() + " " + goal.getDebugStateKey());
        });
    }

    @GameTest(templateName = ARENA, batchId = "p43_shared_stair_continuous_runner",
            tickLimit = 140, required = true)
    public void namedRetainsAlignedSharedStairDuringContinuousForwardRunnerDrift(TestContext c) {
        exerciseAlignedSharedStairDrift(c, false);
    }

    @GameTest(templateName = ARENA, batchId = "p43_shared_stair_abrupt_relocation",
            tickLimit = 140, required = true)
    public void namedRejectsStaleAlignedSharedStairAfterAbruptRunnerRelocation(TestContext c) {
        exerciseAlignedSharedStairDrift(c, true);
    }

    private static void exerciseAlignedSharedStairDrift(TestContext c, boolean abrupt) {
        for (int x = 1; x <= 30; x++) for (int z = 2; z <= 13; z++) {
            c.setBlockState(new BlockPos(x, 0, z), Blocks.BEDROCK);
            c.setBlockState(new BlockPos(x, 1, z), Blocks.STONE);
            for (int y = 2; y <= 12; y++) c.setBlockState(new BlockPos(x, y, z), Blocks.AIR);
        }
        for (int x = 6; x <= 30; x++) for (int z = 6; z <= 13; z++)
            for (int y = 2; y <= 8; y++) c.setBlockState(new BlockPos(x, y, z), Blocks.BEDROCK);
        PlayerEntity player = c.createMockPlayer(GameMode.SURVIVAL);
        player.refreshPositionAndAngles(c.getAbsolute(new Vec3d(18.98, 9, 6.5)), 0, 0);
        player.setInvulnerable(true);
        player.setOnGround(true);
        NamedCrewCrossedEntity builder = spawn(c, new BlockPos(5, 2, 6), player);
        builder.refreshPositionAndAngles(c.getAbsolute(new Vec3d(5.5, 2, 6.85)), -90, 0);
        builder.setOnGround(true);
        builder.addCommandTag("crossed_nomad.terrain_debug");
        NamedCrewCrossedEntity follower = spawn(c, new BlockPos(3, 2, 6), player);
        follower.setAiDisabled(true);
        emptyMaterial(follower);
        UUID builderId = builder.getUuid(), followerId = follower.getUuid(), playerId = player.getUuid();
        BlockPos source = c.getAbsolutePos(new BlockPos(5, 2, 6));
        BlockPos first = c.getAbsolutePos(new BlockPos(5, 2, 7));
        int material = builder.getBuildBlocksAvailable();
        c.assertTrue(builder.getBoundingBox().intersects(new net.minecraft.util.math.Box(first)),
                "offcenter source must require genuine centering before payment");
        int[] reservedAt = {-1};
        long[] plannedAt = {Long.MIN_VALUE};
        Object[] action = {null};
        BlockPos[] originalTarget = {null};
        Vec3d[] previous = {builder.getPos(), player.getPos()};
        double[] travel = {0};
        boolean[] crossedGenericDriftWhileUnpaid = {false};
        c.runAtEveryTick(() -> {
            int tick = (int) c.getTick();
            var goal = builder.getTraversalGoal();
            String state = goal.getDebugStateKey();
            c.assertTrue(builder.isAlive() && builder.getUuid().equals(builderId)
                    && follower.isAlive() && follower.getUuid().equals(followerId)
                    && player.isAlive() && player.getUuid().equals(playerId)
                    && builder.getTarget() == player && follower.getTarget() == player,
                    "original actor and target identities changed");
            c.assertTrue(builder.getPos().distanceTo(previous[0]) <= 1.15D,
                    "nonphysical builder displacement");
            c.assertTrue(!c.getWorld().getBlockCollisions(builder,
                    builder.getBoundingBox().contract(.015D)).iterator().hasNext(),
                    "builder intersects terrain");
            previous[0] = builder.getPos();
            c.assertTrue(player.isOnGround(), "runner left solid crown");
            boolean built = c.getWorld().getBlockState(first).isOf(Blocks.COBBLESTONE);
            Object witness = readStairFixtureField(goal, "frontWallStair");
            Object pending = readStairFixtureField(goal, "pendingAction");
            long currentPlannedAt = (Long) readStairFixtureField(goal, "pendingActionPlannedAt");
            boolean leased = Boolean.TRUE.equals(readStairFixtureField(goal, "plannedRouteReserved"));

            if (reservedAt[0] < 0 && witness != null && !built && leased
                    && pending != null && first.equals(callStairFixtureMethod(pending, "blockPos"))
                    && "PLACE_STEP".equals(String.valueOf(callStairFixtureMethod(pending, "type")))) {
                c.assertTrue(builder.isOnGround() && builder.getBlockPos().equals(source)
                        && builder.getBuildBlocksAvailable() == material
                        && callStairFixtureMethod(witness, "action").equals(pending),
                        "fixture requires real unpaid exact source reservation");
                c.assertTrue(net.minecraft.util.math.Direction.EAST.equals(callStairFixtureMethod(witness, "face"))
                        && net.minecraft.util.math.Direction.SOUTH.equals(callStairFixtureMethod(witness, "side"))
                        && player.getBlockZ() == source.getZ()
                        && player.getBlockX() - source.getX() > 12,
                        "fixture requires distant laterally aligned shared stair");
                reservedAt[0] = tick;
                plannedAt[0] = currentPlannedAt;
                action[0] = pending;
                originalTarget[0] = player.getBlockPos().toImmutable();
                CrossedNomad.LOGGER.info("P43_STAIR_DRIFT_RESERVED abrupt={} tick={} actor={} runner={} state={}",
                        abrupt, tick, builder.getPos(), player.getPos(), state);
                if (abrupt) {
                    // Deliberately discontinuous target movement only; the
                    // actor is never repositioned. Same crown and same UUID.
                    player.refreshPositionAndAngles(c.getAbsolute(new Vec3d(29.5, 9, 6.5)), 0, 0);
                    player.setOnGround(true);
                    c.assertTrue(player.getBlockPos().getSquaredDistance(originalTarget[0]) > 49,
                            "negative control must exceed original drift bound");
                    return;
                }
            }
            if (reservedAt[0] >= 0 && abrupt && tick > reservedAt[0]) {
                c.assertTrue(!built && builder.getBuildBlocksAvailable() == material,
                        "P43_STAIR_DRIFT_ABRUPT_RED: stale unpaid action mutated after relocation");
                c.assertTrue(!leased || currentPlannedAt != plannedAt[0] || !action[0].equals(pending),
                        "P43_STAIR_DRIFT_ABRUPT_RED: old reservation survived discontinuous relocation");
                CrossedNomad.LOGGER.info("P43_STAIR_DRIFT_ABRUPT_PASS tick={} state={}", tick, state);
                builder.discard(); follower.discard(); player.discard(); c.complete();
                return;
            }
            if (reservedAt[0] >= 0) {
                double drift = player.getBlockPos().getSquaredDistance(originalTarget[0]);
                if (!built) {
                    c.assertTrue(builder.getBuildBlocksAvailable() == material,
                            "unexpected off-stair debit");
                    if (drift >= 4) crossedGenericDriftWhileUnpaid[0] = true;
                    c.assertTrue(leased && currentPlannedAt == plannedAt[0]
                            && action[0].equals(pending) && witness != null,
                            "P43_STAIR_DRIFT_PENDING_RED: original unpaid staircase reservation lost: "
                            + "tick=" + tick + " driftSquared=" + drift + " actor=" + builder.getPos()
                            + " runner=" + player.getPos() + " " + state);
                }
                if (built && builder.isOnGround() && builder.getBlockPos().equals(first.up())) {
                    c.assertTrue(crossedGenericDriftWhileUnpaid[0],
                            "P43_STAIR_DRIFT_FIXTURE_INVALID: paid before crossing generic drift");
                    c.assertTrue(builder.getBuildBlocksAvailable() == material - 1,
                            "one support must consume exactly one material");
                    if (drift > 49) {
                        c.assertTrue(witness != null && Boolean.TRUE.equals(callStairFixtureMethod(witness, "completed")),
                                "P43_STAIR_DRIFT_COMPLETED_RED: completed paid witness lost on continuous crown");
                        CrossedNomad.LOGGER.info("P43_STAIR_DRIFT_PASS tick={} driftSquared={} travel={} state={}",
                                tick, drift, travel[0], state);
                        builder.discard(); follower.discard(); player.discard(); c.complete();
                        return;
                    }
                }
                if (tick - reservedAt[0] < 29) {
                    player.move(MovementType.SELF, new Vec3d(.36, -.08, 0));
                    double step = player.getPos().distanceTo(previous[1]);
                    c.assertTrue(step >= .28D && step <= .36D + 1.0E-6
                            && player.getBlockY() == originalTarget[0].getY()
                            && player.getBlockZ() == originalTarget[0].getZ(),
                            "runner must physically move forward at fixed height and lateral alignment");
                    travel[0] += step;
                    previous[1] = player.getPos();
                }
                CrossedNomad.LOGGER.info("P43_STAIR_DRIFT_TRACE tick={} driftSquared={} built={} actor={} runner={} state={}",
                        tick, drift, built, builder.getPos(), player.getPos(), state);
            }
            if (tick >= 100) c.throwGameTestException(
                    "P43_STAIR_DRIFT_FIXTURE_INVALID: no qualified grounded paid continuation: " + state);
        });
    }

    @GameTest(templateName = ARENA, batchId = "p43_shared_stair_short_abrupt_relocation",
            tickLimit = 140, required = true)
    public void namedRejectsAlignedStairAfterFourCellAbruptRelocation(TestContext c) {
        exerciseAlignedStairObservationLoss(c, false);
    }

    @GameTest(templateName = ARENA, batchId = "p43_shared_stair_unsupported_crown",
            tickLimit = 140, required = true)
    public void namedRejectsAlignedStairAfterSupportedCrownObservationBreaks(TestContext c) {
        exerciseAlignedStairObservationLoss(c, true);
    }

    private static void exerciseAlignedStairObservationLoss(TestContext c, boolean unsupported) {
        for (int x = 1; x <= 30; x++) for (int z = 2; z <= 13; z++) {
            c.setBlockState(new BlockPos(x, 0, z), Blocks.BEDROCK);
            c.setBlockState(new BlockPos(x, 1, z), Blocks.STONE);
            for (int y = 2; y <= 12; y++) c.setBlockState(new BlockPos(x, y, z), Blocks.AIR);
        }
        for (int x = 6; x <= 30; x++) for (int z = 6; z <= 13; z++)
            for (int y = 2; y <= 8; y++) c.setBlockState(new BlockPos(x, y, z), Blocks.BEDROCK);
        PlayerEntity player = c.createMockPlayer(GameMode.SURVIVAL);
        player.refreshPositionAndAngles(c.getAbsolute(new Vec3d(18.98, 9, 6.5)), 0, 0);
        player.setInvulnerable(true);
        player.setOnGround(true);
        NamedCrewCrossedEntity builder = spawn(c, new BlockPos(5, 2, 6), player);
        builder.refreshPositionAndAngles(c.getAbsolute(new Vec3d(5.5, 2, 6.85)), -90, 0);
        builder.setOnGround(true);
        builder.addCommandTag("crossed_nomad.terrain_debug");
        NamedCrewCrossedEntity follower = spawn(c, new BlockPos(3, 2, 6), player);
        follower.setAiDisabled(true);
        emptyMaterial(follower);
        UUID builderId = builder.getUuid(), followerId = follower.getUuid(), playerId = player.getUuid();
        BlockPos source = c.getAbsolutePos(new BlockPos(5, 2, 6));
        BlockPos first = c.getAbsolutePos(new BlockPos(5, 2, 7));
        int material = builder.getBuildBlocksAvailable();
        c.assertTrue(builder.getBoundingBox().intersects(new net.minecraft.util.math.Box(first)),
                "offcenter source must require genuine centering before payment");
        int[] reservedAt = {-1};
        long[] plannedAt = {Long.MIN_VALUE};
        Object[] action = {null};
        BlockPos[] originalTarget = {null};
        Vec3d[] previous = {builder.getPos(), player.getPos()};
        c.runAtEveryTick(() -> {
            int tick = (int) c.getTick();
            var goal = builder.getTraversalGoal();
            String state = goal.getDebugStateKey();
            c.assertTrue(builder.isAlive() && builder.getUuid().equals(builderId)
                    && follower.isAlive() && follower.getUuid().equals(followerId)
                    && player.isAlive() && player.getUuid().equals(playerId)
                    && builder.getTarget() == player && follower.getTarget() == player,
                    "original actor and target identities changed");
            c.assertTrue(builder.getPos().distanceTo(previous[0]) <= 1.15D,
                    "nonphysical builder displacement");
            c.assertTrue(!c.getWorld().getBlockCollisions(builder,
                    builder.getBoundingBox().contract(.015D)).iterator().hasNext(),
                    "builder intersects terrain");
            previous[0] = builder.getPos();
            c.assertTrue(player.isOnGround(), "runner must remain grounded");
            boolean built = c.getWorld().getBlockState(first).isOf(Blocks.COBBLESTONE);
            Object witness = readStairFixtureField(goal, "frontWallStair");
            Object pending = readStairFixtureField(goal, "pendingAction");
            long currentPlannedAt = (Long) readStairFixtureField(goal, "pendingActionPlannedAt");
            boolean leased = Boolean.TRUE.equals(readStairFixtureField(goal, "plannedRouteReserved"));
            if (reservedAt[0] < 0 && witness != null && !built && leased
                    && pending != null && first.equals(callStairFixtureMethod(pending, "blockPos"))
                    && "PLACE_STEP".equals(String.valueOf(callStairFixtureMethod(pending, "type")))) {
                c.assertTrue(builder.isOnGround() && builder.getBlockPos().equals(source)
                        && builder.getBuildBlocksAvailable() == material
                        && callStairFixtureMethod(witness, "action").equals(pending),
                        "fixture requires real unpaid exact source reservation");
                c.assertTrue(net.minecraft.util.math.Direction.EAST.equals(callStairFixtureMethod(witness, "face"))
                        && net.minecraft.util.math.Direction.SOUTH.equals(callStairFixtureMethod(witness, "side"))
                        && player.getBlockZ() == source.getZ()
                        && player.getBlockX() - source.getX() > 12,
                        "fixture requires distant laterally aligned shared stair");
                reservedAt[0] = tick;
                plannedAt[0] = currentPlannedAt;
                action[0] = pending;
                originalTarget[0] = player.getBlockPos().toImmutable();
                CrossedNomad.LOGGER.info("P43_STAIR_OBSERVATION_RESERVED unsupported={} tick={} state={}",
                        unsupported, tick, state);
                if (!unsupported) {
                    // Same crown, same UUID, same lateral projection, but
                    // a discontinuous four-cell jump WITHIN legacy radius.
                    player.refreshPositionAndAngles(c.getAbsolute(new Vec3d(22.98, 9, 6.5)), 0, 0);
                    player.setOnGround(true);
                    c.assertTrue(player.getBlockPos().getSquaredDistance(originalTarget[0]) == 16,
                            "short teleport must remain within original seven-cell radius");
                    return;
                }
            }
            if (reservedAt[0] >= 0) {
                double drift = player.getBlockPos().getSquaredDistance(originalTarget[0]);
                boolean oldLease = leased && currentPlannedAt == plannedAt[0] && action[0].equals(pending);
                CrossedNomad.LOGGER.info("P43_STAIR_OBSERVATION_TRACE unsupported={} tick={} drift={} oldLease={} built={} state={}",
                        unsupported, tick, drift, oldLease, built, state);
                c.assertTrue(!built && builder.getBuildBlocksAvailable() == material,
                        "P43_STAIR_OBSERVATION_RED: stale action mutated after observation loss");
                if (drift >= 4 && tick > reservedAt[0]) {
                    c.assertTrue(drift <= 49 && player.getBlockY() == originalTarget[0].getY()
                            && player.getBlockZ() == originalTarget[0].getZ(),
                            "negative must stay inside legacy radius and retain lateral projection");
                    c.assertTrue(!oldLease,
                            "P43_STAIR_OBSERVATION_RED: stale aligned reservation retained after "
                            + (unsupported ? "unsupported crown" : "short abrupt relocation")
                            + " tick=" + tick + " driftSquared=" + drift + " " + state);
                    CrossedNomad.LOGGER.info("P43_STAIR_OBSERVATION_PASS unsupported={} tick={} drift={}",
                            unsupported, tick, drift);
                    builder.discard(); follower.discard(); player.discard(); c.complete();
                    return;
                }
                if (unsupported) {
                    // The runner really walks onto the neighboring supported
                    // crown. Remove the PREVIOUS observation's support after
                    // that move, before the next Goal tick. The live runner
                    // remains grounded, but the traversed crown has broken.
                    player.move(MovementType.SELF, new Vec3d(.36, -.08, 0));
                    double step = player.getPos().distanceTo(previous[1]);
                    c.assertTrue(step >= .28D && step <= .36D + 1.0E-6
                            && player.getBlockY() == originalTarget[0].getY()
                            && player.getBlockZ() == originalTarget[0].getZ(),
                            "runner must physically advance along crown");
                    previous[1] = player.getPos();
                    if (tick == reservedAt[0]) {
                        c.assertTrue(!player.getBlockPos().equals(originalTarget[0]),
                                "first runner move must cross into adjacent crown cell");
                        c.getWorld().setBlockState(originalTarget[0].down(),
                                Blocks.AIR.getDefaultState());
                        c.assertTrue(c.getWorld().getBlockState(originalTarget[0].down()).isAir()
                                && c.getWorld().getBlockState(player.getBlockPos().down()).isOf(Blocks.BEDROCK),
                                "previous observed cell unsupported, current cell still supported");
                    }
                }
            }
            if (tick >= 100) c.throwGameTestException(
                    "P43_STAIR_OBSERVATION_FIXTURE_INVALID: no qualified pending aligned stair: " + state);
        });
    }

    /**
     * Two autonomous builders at the precise boundary of a real active lease.
     * The second actor's actual certified first support moves AWAY from the
     * other builder, so its reserved action and stand may be outside both
     * corridors even though the actor's current stand is inside the old
     * broad wait radius. Observe actual admitted plan/decision, never inject
     * a task, claim, escalation, route or actor motion.
     */
    @GameTest(templateName = ARENA, batchId = "p43_independent_certified_stair_shared_yield",
            tickLimit = 240, required = true)
    public void namedIndependentCertifiedStairMayLeaveOtherBuildersWideWaitRadius(TestContext c) {
        for (int x = 1; x <= 31; x++) for (int z = 1; z <= 14; z++) {
            c.setBlockState(new BlockPos(x, 0, z), Blocks.BEDROCK);
            c.setBlockState(new BlockPos(x, 1, z), Blocks.STONE);
            for (int y = 2; y <= 9; y++) c.setBlockState(new BlockPos(x, y, z), Blocks.AIR);
        }
        for (int x = 2; x <= 30; x++) for (int z = 6; z <= 13; z++)
            for (int y = 2; y <= 5; y++) c.setBlockState(new BlockPos(x, y, z), Blocks.BEDROCK);
        PlayerEntity player = c.createMockPlayer(GameMode.SURVIVAL);
        player.refreshPositionAndAngles(c.getAbsolute(new Vec3d(29.5, 6, 12.5)), 0, 0);
        player.setInvulnerable(true); player.setOnGround(true);
        NamedCrewCrossedEntity owner = spawn(c, new BlockPos(3, 2, 5), player);
        owner.refreshPositionAndAngles(c.getAbsolute(new Vec3d(3.85, 2, 5.5)), 0, 0);
        owner.setOnGround(true);
        owner.addCommandTag("crossed_nomad.terrain_debug");
        UUID ownerId = owner.getUuid(), playerId = player.getUuid();
        BlockPos ownerBlock = c.getAbsolutePos(new BlockPos(4, 2, 5));
        int ownerMaterial = owner.getBuildBlocksAvailable();
        NamedCrewCrossedEntity[] candidate = {null};
        UUID[] candidateId = {null};
        BlockPos[] candidateSource = {null}, candidateBlock = {null};
        int[] candidateMaterial = {-1}, qualifyingAt = {-1};
        Object[] priorLease = {null};
        boolean[] ownerReservationObserved = {false};
        Vec3d[] last = {owner.getPos(), player.getPos(), null};
        double[] travel = {0};
        c.runAtEveryTick(() -> {
            int tick = (int)c.getTick();
            c.assertTrue(owner.isAlive() && owner.getUuid().equals(ownerId)
                    && owner.getTarget() == player && player.isAlive()
                    && player.getUuid().equals(playerId) && player.isOnGround()
                    && owner.getPos().distanceTo(last[0]) <= 1.15
                    && !c.getWorld().getBlockCollisions(owner,
                            owner.getBoundingBox().contract(.015D)).iterator().hasNext(),
                    "YIELD_FIXTURE_INVALID: original owner/target or physics changed");
            last[0] = owner.getPos();
            Object lease = actualYieldLease(c, owner);
            var ownerGoal = owner.getTraversalGoal();
            Object ownerAction = readStairFixtureField(ownerGoal, "pendingAction");
            // The previous run observed the owner reserve at 11 and finish
            // before 20. Starting the candidate only at reservation made its
            // second independently fresh failure (22) too late to compete.
            // Allow the original autonomous candidate to accumulate its own
            // first failure beforehand; require the real lease at decision.
            if (candidate[0] == null && tick >= 5) {
                int radius = Math.max(6, Math.min(48, owner.getEffectiveBreachCoordinationRange()*2));
                c.assertTrue(radius >= 6 && radius <= 22,
                        "YIELD_FIXTURE_INVALID: owner corridor cannot fit arena: " + radius);
                BlockPos local = new BlockPos(4 + radius, 2, 5);
                candidate[0] = spawn(c, local, player);
                candidate[0].addCommandTag("crossed_nomad.terrain_debug");
                candidate[0].getTraversalGoal().p43EnableGameTestEvents();
                candidateId[0] = candidate[0].getUuid();
                candidateSource[0] = c.getAbsolutePos(local);
                candidateBlock[0] = c.getAbsolutePos(local.east());
                candidateMaterial[0] = candidate[0].getBuildBlocksAvailable();
                last[2] = candidate[0].getPos();
                CrossedNomad.LOGGER.info("YIELD_CANDIDATE_SPAWN tick={} source={} expectedRadius={}",
                        tick,candidateSource[0],radius);
            }
            if (!ownerReservationObserved[0] && lease != null && ownerAction != null
                    && Boolean.TRUE.equals(readStairFixtureField(ownerGoal, "plannedRouteReserved"))
                    && "PLACE_STEP".equals(String.valueOf(callStairFixtureMethod(ownerAction, "type")))
                    && ownerBlock.equals(callStairFixtureMethod(ownerAction, "blockPos"))
                    && ownerBlock.equals(callStairFixtureMethod(lease, "actionBlock"))
                    && c.getWorld().getBlockState(ownerBlock).isAir()
                    && owner.getBuildBlocksAvailable() == ownerMaterial) {
                ownerReservationObserved[0] = true;
                CrossedNomad.LOGGER.info("YIELD_OWNER_RESERVED tick={} owner={} source={} action={} radius={} candidate={}",
                        tick,ownerId,owner.getBlockPos(),ownerBlock,
                        callStairFixtureMethod(lease,"corridorRadius"),candidateSource[0]);
            }
            if (candidate[0] != null) {
                var actor = candidate[0];
                var goal = actor.getTraversalGoal();
                c.assertTrue(actor.isAlive() && actor.getUuid().equals(candidateId[0])
                        && actor.getTarget() == player && actor.getPos().distanceTo(last[2]) <= 1.15
                        && !c.getWorld().getBlockCollisions(actor,
                                actor.getBoundingBox().contract(.015D)).iterator().hasNext(),
                        "YIELD_FIXTURE_INVALID: candidate identity or physical body changed");
                last[2] = actor.getPos();
                var events = goal.p43DrainGameTestEvents();
                for (var event : events) {
                    if (!"FRONT_WALL".equals(event.get("site")) || !"RESULT".equals(event.get("type"))
                            || ((Number)event.get("expandedNodes")).longValue() < 0) continue;
                    CrossedNomad.LOGGER.info("YIELD_CERT tick={} event={} ownerLease={} candidate={} state={}",
                            tick, event, lease, actor.getPos(), goal.getDebugStateKey());
                    if (qualifyingAt[0] >= 0 || !ownerReservationObserved[0]
                            || lease == null || priorLease[0] == null
                            || !ownerBlock.equals(callStairFixtureMethod(lease, "actionBlock"))
                            || !sameYieldLease(lease, priorLease[0])
                            || !"PLACE_STEP".equals(event.get("firstType"))
                            || !candidateSource[0].toShortString().equals(event.get("firstSource"))
                            || !candidateBlock[0].toShortString().equals(event.get("firstBlock"))
                            || !candidateBlock[0].up().toShortString().equals(event.get("firstStand"))
                            || !goal.getDebugStateKey().contains("probe=FAILED")
                            || !goal.getDebugStateKey().contains("escalation=true")) continue;
                    double radius = ((Number)callStairFixtureMethod(lease, "corridorRadius")).doubleValue();
                    double candidateRadius = Math.max(6, Math.min(48, actor.getEffectiveBreachCoordinationRange()*2.0));
                    if ("COMPLETED".equals(callStairFixtureMethod(lease, "actionType"))) continue;
                    var cells = (List<?>)callStairFixtureMethod(lease, "corridorCells");
                    boolean sourceInside = false, independent = true;
                    for (Object cell : cells) {
                        BlockPos p = (BlockPos)cell;
                        sourceInside |= p.getSquaredDistance(candidateSource[0]) <= radius * radius;
                        double combined = Math.max(radius, candidateRadius);
                        independent &= p.getSquaredDistance(candidateBlock[0]) > combined*combined
                                && p.getSquaredDistance(candidateBlock[0].up()) > combined*combined;
                    }
                    if (!sourceInside || !independent) continue;
                    var objective = (com.branrod.crossednomad.entity.ai.TraversalObjective)
                            readStairFixtureField(goal, "objective");
                    c.assertTrue(objective != null && objective.target() == player
                            && objective.position().equals(player.getBlockPos())
                            && playerId.equals(callStairFixtureMethod(lease, "objectiveToken"))
                            && ownerId.equals(callStairFixtureMethod(lease, "owner")),
                            "YIELD_FIXTURE_INVALID: actual live lease/objective identity mismatch");
                    c.assertTrue(actor.isOnGround() && actor.getBlockPos().equals(candidateSource[0])
                            && c.getWorld().getBlockState(candidateBlock[0]).isAir()
                            && actor.getBuildBlocksAvailable() == candidateMaterial[0],
                            "YIELD_FIXTURE_INVALID: independent support must be real and unpaid at decision");
                    qualifyingAt[0] = tick;
                    CrossedNomad.LOGGER.info("YIELD_QUALIFIED tick={} radius={} candidateRadius={} ownerCells={} source={} firstBlock={} firstStand={} event={}",
                            tick, radius, candidateRadius, cells, candidateSource[0],
                            candidateBlock[0], candidateBlock[0].up(), event);
                    if (Boolean.TRUE.equals(event.get("sharedRouteYield"))) {
                        c.assertTrue(readStairFixtureField(goal, "pendingAction") == null
                                && !Boolean.TRUE.equals(readStairFixtureField(goal, "plannedRouteReserved"))
                                && actor.getNavigation().isIdle(),
                                "YIELD_FIXTURE_INVALID: deferral did not leave idle unreserved original actor");
                        c.throwGameTestException("YIELD_CERTIFIED_INDEPENDENT_RED: confirmed actual shared yield discarded "
                                + "a fully certified independent first action outside both active reservation radii");
                    }
                    Object action = readStairFixtureField(goal, "pendingAction");
                    c.assertTrue(action != null && candidateBlock[0].equals(callStairFixtureMethod(action, "blockPos"))
                            && Boolean.TRUE.equals(readStairFixtureField(goal, "plannedRouteReserved"))
                            && sameYieldLease(lease, actualYieldLease(c, owner)),
                            "YIELD_FIXTURE_INVALID: no exact independent reservation with original owner retained");
                }
                if (qualifyingAt[0] >= 0 && actor.isOnGround()
                        && actor.getBlockPos().equals(candidateBlock[0].up())
                        && c.getWorld().getBlockState(candidateBlock[0]).isOf(Blocks.COBBLESTONE)) {
                    c.assertTrue(actor.getBuildBlocksAvailable() == candidateMaterial[0]-1 && travel[0] >= .25,
                            "YIELD_FIXTURE_INVALID: exact debit and live runner motion required");
                    CrossedNomad.LOGGER.info("YIELD_CERTIFIED_INDEPENDENT_PASS tick={} qualifiedAt={}",tick,qualifyingAt[0]);
                    actor.discard(); owner.discard(); player.discard(); c.complete(); return;
                }
            }
            priorLease[0] = lease;
            player.move(MovementType.SELF,new Vec3d(tick%20<10?.025:-.025,-.08,0));
            travel[0] += player.getPos().distanceTo(last[1]); last[1] = player.getPos();
            if (tick%10 == 0) CrossedNomad.LOGGER.info("YIELD_TRACE tick={} ownerLease={} owner={} candidate={} qualified={}",
                    tick,lease,ownerGoal.getDebugStateKey(),candidate[0]==null?"not spawned":candidate[0].getTraversalGoal().getDebugStateKey(),qualifyingAt[0]);
            if (tick>=210)c.throwGameTestException("YIELD_FIXTURE_INVALID: no actual simultaneous independent "
                    +"confirmed proof/lease and physical landing; candidate="+(candidate[0]!=null)+" qualified="+qualifyingAt[0]);
        });
    }

    /** Same autonomous competing certificates, but the first action touches
     * the actual owner's symmetric corridor radius. This must still yield. */
    @GameTest(templateName = ARENA, batchId = "p43_conflicting_certified_stair_shared_yield",
            tickLimit = 100, required = true)
    public void namedConflictingCertifiedStairStillYieldsToOriginalBuilder(TestContext c) {
        for (int x = 1; x <= 31; x++) for (int z = 1; z <= 14; z++) {
            c.setBlockState(new BlockPos(x, 0, z), Blocks.BEDROCK);
            c.setBlockState(new BlockPos(x, 1, z), Blocks.STONE);
            for (int y = 2; y <= 9; y++) c.setBlockState(new BlockPos(x, y, z), Blocks.AIR);
        }
        for (int x = 2; x <= 30; x++) for (int z = 6; z <= 13; z++)
            for (int y = 2; y <= 5; y++) c.setBlockState(new BlockPos(x, y, z), Blocks.BEDROCK);
        PlayerEntity player = c.createMockPlayer(GameMode.SURVIVAL);
        player.refreshPositionAndAngles(c.getAbsolute(new Vec3d(29.5, 6, 12.5)), 0, 0);
        player.setInvulnerable(true); player.setOnGround(true);
        NamedCrewCrossedEntity owner = spawn(c, new BlockPos(3, 2, 5), player);
        owner.refreshPositionAndAngles(c.getAbsolute(new Vec3d(3.85, 2, 5.5)), 0, 0);
        owner.setOnGround(true);
        owner.addCommandTag("crossed_nomad.terrain_debug");
        UUID ownerId = owner.getUuid(), playerId = player.getUuid();
        BlockPos ownerBlock = c.getAbsolutePos(new BlockPos(4, 2, 5));
        int ownerMaterial = owner.getBuildBlocksAvailable();
        NamedCrewCrossedEntity[] candidate = {null};
        UUID[] candidateId = {null};
        BlockPos[] candidateSource = {null}, candidateBlock = {null};
        int[] candidateMaterial = {-1}, qualifyingAt = {-1};
        Object[] priorLease = {null};
        boolean[] ownerReservationObserved = {false};
        Vec3d[] last = {owner.getPos(), player.getPos(), null};
        double[] travel = {0};
        c.runAtEveryTick(() -> {
            int tick = (int)c.getTick();
            c.assertTrue(owner.isAlive() && owner.getUuid().equals(ownerId)
                    && owner.getTarget() == player && player.isAlive()
                    && player.getUuid().equals(playerId) && player.isOnGround()
                    && owner.getPos().distanceTo(last[0]) <= 1.15
                    && !c.getWorld().getBlockCollisions(owner,
                            owner.getBoundingBox().contract(.015D)).iterator().hasNext(),
                    "YIELD_CONFLICT_FIXTURE_INVALID: original owner/target or physics changed");
            last[0] = owner.getPos();
            Object lease = actualYieldLease(c, owner);
            var ownerGoal = owner.getTraversalGoal();
            Object ownerAction = readStairFixtureField(ownerGoal, "pendingAction");
            // The previous run observed the owner reserve at 11 and finish
            // before 20. Starting the candidate only at reservation made its
            // second independently fresh failure (22) too late to compete.
            // Allow the original autonomous candidate to accumulate its own
            // first failure beforehand; require the real lease at decision.
            if (candidate[0] == null && tick >= 5) {
                int radius = Math.max(6, Math.min(48, owner.getEffectiveBreachCoordinationRange()*2));
                c.assertTrue(radius >= 6 && radius <= 22,
                        "YIELD_CONFLICT_FIXTURE_INVALID: owner corridor cannot fit arena: " + radius);
                BlockPos local = new BlockPos(4 + radius - 1, 2, 5);
                candidate[0] = spawn(c, local, player);
                candidate[0].addCommandTag("crossed_nomad.terrain_debug");
                candidate[0].getTraversalGoal().p43EnableGameTestEvents();
                candidateId[0] = candidate[0].getUuid();
                candidateSource[0] = c.getAbsolutePos(local);
                candidateBlock[0] = c.getAbsolutePos(local.east());
                candidateMaterial[0] = candidate[0].getBuildBlocksAvailable();
                last[2] = candidate[0].getPos();
                CrossedNomad.LOGGER.info("YIELD_CONFLICT_CANDIDATE_SPAWN tick={} source={} expectedRadius={}",
                        tick,candidateSource[0],radius);
            }
            if (!ownerReservationObserved[0] && lease != null && ownerAction != null
                    && Boolean.TRUE.equals(readStairFixtureField(ownerGoal, "plannedRouteReserved"))
                    && "PLACE_STEP".equals(String.valueOf(callStairFixtureMethod(ownerAction, "type")))
                    && ownerBlock.equals(callStairFixtureMethod(ownerAction, "blockPos"))
                    && ownerBlock.equals(callStairFixtureMethod(lease, "actionBlock"))
                    && c.getWorld().getBlockState(ownerBlock).isAir()
                    && owner.getBuildBlocksAvailable() == ownerMaterial) {
                ownerReservationObserved[0] = true;
                CrossedNomad.LOGGER.info("YIELD_CONFLICT_OWNER_RESERVED tick={} owner={} source={} action={} radius={} candidate={}",
                        tick,ownerId,owner.getBlockPos(),ownerBlock,
                        callStairFixtureMethod(lease,"corridorRadius"),candidateSource[0]);
            }
            if (candidate[0] != null) {
                var actor = candidate[0];
                var goal = actor.getTraversalGoal();
                c.assertTrue(actor.isAlive() && actor.getUuid().equals(candidateId[0])
                        && actor.getTarget() == player && actor.getPos().distanceTo(last[2]) <= 1.15
                        && !c.getWorld().getBlockCollisions(actor,
                                actor.getBoundingBox().contract(.015D)).iterator().hasNext(),
                        "YIELD_CONFLICT_FIXTURE_INVALID: candidate identity or physical body changed");
                last[2] = actor.getPos();
                var events = goal.p43DrainGameTestEvents();
                for (var event : events) {
                    if (!"FRONT_WALL".equals(event.get("site")) || !"RESULT".equals(event.get("type"))
                            || ((Number)event.get("expandedNodes")).longValue() < 0) continue;
                    CrossedNomad.LOGGER.info("YIELD_CONFLICT_CERT tick={} event={} ownerLease={} candidate={} state={}",
                            tick, event, lease, actor.getPos(), goal.getDebugStateKey());
                    if (qualifyingAt[0] >= 0 || !ownerReservationObserved[0]
                            || lease == null || priorLease[0] == null
                            || !ownerBlock.equals(callStairFixtureMethod(lease, "actionBlock"))
                            || !sameYieldLease(lease, priorLease[0])
                            || !"PLACE_STEP".equals(event.get("firstType"))
                            || !candidateSource[0].toShortString().equals(event.get("firstSource"))
                            || !candidateBlock[0].toShortString().equals(event.get("firstBlock"))
                            || !candidateBlock[0].up().toShortString().equals(event.get("firstStand"))
                            || !goal.getDebugStateKey().contains("probe=FAILED")
                            || !goal.getDebugStateKey().contains("escalation=true")) continue;
                    double radius = ((Number)callStairFixtureMethod(lease, "corridorRadius")).doubleValue();
                    double candidateRadius = Math.max(6, Math.min(48, actor.getEffectiveBreachCoordinationRange()*2.0));
                    if ("COMPLETED".equals(callStairFixtureMethod(lease, "actionType"))) continue;
                    var cells = (List<?>)callStairFixtureMethod(lease, "corridorCells");
                    boolean sourceInside = false, independent = true;
                    for (Object cell : cells) {
                        BlockPos p = (BlockPos)cell;
                        sourceInside |= p.getSquaredDistance(candidateSource[0]) <= radius * radius;
                        double combined = Math.max(radius, candidateRadius);
                        independent &= p.getSquaredDistance(candidateBlock[0]) > combined*combined
                                && p.getSquaredDistance(candidateBlock[0].up()) > combined*combined;
                    }
                    if (!sourceInside || independent) continue;
                    var objective = (com.branrod.crossednomad.entity.ai.TraversalObjective)
                            readStairFixtureField(goal, "objective");
                    c.assertTrue(objective != null && objective.target() == player
                            && objective.position().equals(player.getBlockPos())
                            && playerId.equals(callStairFixtureMethod(lease, "objectiveToken"))
                            && ownerId.equals(callStairFixtureMethod(lease, "owner")),
                            "YIELD_CONFLICT_FIXTURE_INVALID: actual live lease/objective identity mismatch");
                    c.assertTrue(actor.isOnGround() && actor.getBlockPos().equals(candidateSource[0])
                            && c.getWorld().getBlockState(candidateBlock[0]).isAir()
                            && actor.getBuildBlocksAvailable() == candidateMaterial[0],
                            "YIELD_CONFLICT_FIXTURE_INVALID: conflicting support must be real and unpaid at decision");
                    qualifyingAt[0] = tick;
                    CrossedNomad.LOGGER.info("YIELD_CONFLICT_QUALIFIED tick={} radius={} candidateRadius={} ownerCells={} source={} firstBlock={} firstStand={} event={}",
                            tick, radius, candidateRadius, cells, candidateSource[0],
                            candidateBlock[0], candidateBlock[0].up(), event);
                    c.assertTrue(Boolean.TRUE.equals(event.get("sharedRouteYield"))
                            && readStairFixtureField(goal, "pendingAction") == null
                            && !Boolean.TRUE.equals(readStairFixtureField(goal, "plannedRouteReserved"))
                            && actualYieldLease(c, actor) == null && actor.getNavigation().isIdle()
                            && sameYieldLease(lease, actualYieldLease(c, owner))
                            && actor.getBuildBlocksAvailable() == candidateMaterial[0]
                            && c.getWorld().getBlockState(candidateBlock[0]).isAir(),
                            "YIELD_CONFLICT_RED: certified overlapping first action must yield without evicting the real owner or spending material");
                    c.assertTrue(travel[0] >= .25,
                            "YIELD_CONFLICT_FIXTURE_INVALID: runner must have moved during real competing proofs");
                    CrossedNomad.LOGGER.info("YIELD_CERTIFIED_CONFLICT_PASS tick={} qualifiedAt={} owner={} candidate={} radius={} candidateRadius={}",
                            tick,qualifyingAt[0],ownerId,candidateId[0],radius,candidateRadius);
                    actor.discard(); owner.discard(); player.discard(); c.complete(); return;
                }
            }
            priorLease[0] = lease;
            player.move(MovementType.SELF,new Vec3d(tick%20<10?.025:-.025,-.08,0));
            travel[0] += player.getPos().distanceTo(last[1]); last[1] = player.getPos();
            if (tick%10 == 0) CrossedNomad.LOGGER.info("YIELD_CONFLICT_TRACE tick={} ownerLease={} owner={} candidate={} qualified={}",
                    tick,lease,ownerGoal.getDebugStateKey(),candidate[0]==null?"not spawned":candidate[0].getTraversalGoal().getDebugStateKey(),qualifyingAt[0]);
            if (tick>=80)c.throwGameTestException("YIELD_CONFLICT_FIXTURE_INVALID: no actual simultaneous conflicting "
                    +"confirmed proof/lease and rejected mutation; candidate="+(candidate[0]!=null)+" qualified="+qualifyingAt[0]);
        });
    }

    /**
     * A single admitted proof may have two equally aligned natural-ground
     * staircase shapes. The diagnostic observer continues only the unused
     * part of that original work slice and returns the original first plan.
     * This is INVALID unless the actual lower-path witness, owner lease,
     * fresh FAILED, same target and complete alternate crown all coincide.
     */
    @GameTest(templateName = ARENA, batchId = "p43_dual_aligned_stair_owner_edge", tickLimit = 100, required = true)
    public void namedAlignedDualStairAtLiveOwnerEdge(TestContext c) {
        for (int x=1;x<=31;x++) for (int z=1;z<=14;z++) {
            c.setBlockState(new BlockPos(x,0,z),Blocks.BEDROCK);
            c.setBlockState(new BlockPos(x,1,z),Blocks.STONE);
            for (int y=2;y<=9;y++) c.setBlockState(new BlockPos(x,y,z),Blocks.AIR);
        }
        // Both full stair sides fit along the same SOUTH face. The right
        // edge is close enough to permit a genuine lower native detour.
        for(int x=2;x<=26;x++)for(int z=6;z<=13;z++)
            for(int y=2;y<=5;y++)c.setBlockState(new BlockPos(x,y,z),Blocks.BEDROCK);
        PlayerEntity player=c.createMockPlayer(GameMode.SURVIVAL);
        player.refreshPositionAndAngles(c.getAbsolute(new Vec3d(22.5,6,12.5)),0,0);
        player.setInvulnerable(true);player.setOnGround(true);
        NamedCrewCrossedEntity owner=spawn(c,new BlockPos(3,2,5),player);
        owner.refreshPositionAndAngles(c.getAbsolute(new Vec3d(3.85,2,5.5)),0,0);
        owner.setOnGround(true);
        owner.addCommandTag("crossed_nomad.terrain_debug");
        UUID ownerId=owner.getUuid(), targetId=player.getUuid();
        BlockPos ownerBlock=c.getAbsolutePos(new BlockPos(4,2,5));
        int ownerMaterial=owner.getBuildBlocksAvailable();
        NamedCrewCrossedEntity[] candidate={null},crowd={null};
        UUID[] candidateId={null};
        BlockPos source=c.getAbsolutePos(new BlockPos(22,2,5));
        BlockPos preferred=c.getAbsolutePos(new BlockPos(21,2,5));
        BlockPos alternate=c.getAbsolutePos(new BlockPos(23,2,5));
        int[] materials={-1};Object[] priorLease={null};
        Vec3d[] previous={owner.getPos(),player.getPos(),null};
        boolean[] observedOwner={false};
        double[] travel={0};
        c.runAtEveryTick(()->{
            int tick=(int)c.getTick();
            c.assertTrue(owner.isAlive()&&owner.getUuid().equals(ownerId)&&owner.getTarget()==player
                    &&player.isAlive()&&player.getUuid().equals(targetId)&&player.isOnGround()
                    &&owner.getPos().distanceTo(previous[0])<=1.15
                    &&!c.getWorld().getBlockCollisions(owner,owner.getBoundingBox().contract(.015)).iterator().hasNext(),
                    "DUAL_STAIR_INVALID owner identity or physics");
            previous[0]=owner.getPos();
            Object lease=actualYieldLease(c,owner);
            Object ownerAction=readStairFixtureField(owner.getTraversalGoal(),"pendingAction");
            if(candidate[0]==null&&tick>=5){
                int radius=Math.max(6,Math.min(48,owner.getEffectiveBreachCoordinationRange()*2));
                c.assertTrue(radius==18,"DUAL_STAIR_INVALID unexpected native radius "+radius);
                candidate[0]=spawn(c,new BlockPos(22,2,5),player);
                candidate[0].addCommandTag("crossed_nomad.terrain_debug");
                candidate[0].addCommandTag("crossed_nomad.gametest_dual_stair");
                candidate[0].getTraversalGoal().p43EnableGameTestEvents();
                candidateId[0]=candidate[0].getUuid();materials[0]=candidate[0].getBuildBlocksAvailable();
                previous[2]=candidate[0].getPos();
                // A live same-target participant on natural ground, not an
                // artificial flag or reservation. It starts away from both
                // actual stair support corridors and runs default goals.
                crowd[0]=spawn(c,new BlockPos(25,2,2),player);
            }
            if(lease!=null&&ownerAction!=null
                    &&Boolean.TRUE.equals(readStairFixtureField(owner.getTraversalGoal(),"plannedRouteReserved"))
                    &&"PLACE_STEP".equals(String.valueOf(callStairFixtureMethod(ownerAction,"type")))
                    &&ownerBlock.equals(callStairFixtureMethod(ownerAction,"blockPos"))
                    &&ownerBlock.equals(callStairFixtureMethod(lease,"actionBlock"))
                    &&c.getWorld().getBlockState(ownerBlock).isAir()&&owner.getBuildBlocksAvailable()==ownerMaterial){
                observedOwner[0]=true;
            }
            if(candidate[0]!=null){
                var actor=candidate[0];var goal=actor.getTraversalGoal();
                c.assertTrue(actor.isAlive()&&actor.getUuid().equals(candidateId[0])&&actor.getTarget()==player
                        &&actor.getPos().distanceTo(previous[2])<=1.15
                        &&!c.getWorld().getBlockCollisions(actor,actor.getBoundingBox().contract(.015)).iterator().hasNext(),
                        "DUAL_STAIR_INVALID candidate identity or physics");
                previous[2]=actor.getPos();
                var events=goal.p43DrainGameTestEvents();
                var proofs=events.stream().filter(e->"DUAL_STAIR_PROOF".equals(e.get("type"))).toList();
                if(!proofs.isEmpty())CrossedNomad.LOGGER.info("DUAL_STAIR_PROOFS tick={} lease={} events={} goal={}",tick,lease,events,goal.getDebugStateKey());
                if(proofs.size()==2&&observedOwner[0]&&lease!=null&&sameYieldLease(lease,priorLease[0])
                        &&ownerBlock.equals(callStairFixtureMethod(lease,"actionBlock"))){
                    var first=proofs.getFirst();var second=proofs.getLast();
                    var result=events.stream().filter(e->"RESULT".equals(e.get("type"))&&"FRONT_WALL".equals(e.get("site"))
                            &&first.get("serverTick").equals(e.get("serverTick"))).toList();
                    long admissions=events.stream().filter(e->"ADMITTED".equals(e.get("type"))&&"FRONT_WALL".equals(e.get("site"))
                            &&first.get("serverTick").equals(e.get("serverTick"))).count();
                    if(admissions!=1||result.size()!=1||!Boolean.TRUE.equals(result.getFirst().get("sharedRouteYield"))
                            ||!goal.getDebugStateKey().contains("probe=FAILED")||!goal.getDebugStateKey().contains("escalation=true")) {
                        priorLease[0]=lease;return;
                    }
                    Object planA=first.get("plan"),planB=second.get("plan");
                    if(!source.equals(actor.getBlockPos())||!source.equals(first.get("source"))||!source.equals(second.get("source"))
                            ||!preferred.equals(firstStairFixtureMutation(planA))||!alternate.equals(firstStairFixtureMutation(planB))
                            ||!"WEST".equals(first.get("side"))||!"EAST".equals(second.get("side"))
                            ||!"SOUTH".equals(first.get("face"))||!"SOUTH".equals(second.get("face"))) {
                        priorLease[0]=lease;return;
                    }
                    c.assertTrue(Boolean.TRUE.equals(first.get("first"))&&Boolean.FALSE.equals(second.get("first"))
                            &&first.get("worldTick").equals(second.get("worldTick"))
                            &&first.get("worldTick").equals(readStairFixtureField(goal,"lastFreshProbeAt"))
                            &&targetId.equals(first.get("target"))&&targetId.equals(second.get("target"))
                            &&player.getBlockPos().equals(first.get("targetPos"))&&player.getBlockPos().equals(second.get("targetPos"))
                            &&source.getX()==player.getBlockX()&&first.get("detour").equals(second.get("detour"))
                            &&((BlockPos)first.get("detour")).getZ()>source.getZ()
                            &&first.get("limit").equals(second.get("limit"))
                            &&((Number)first.get("remaining")).intValue()>((Number)second.get("remaining")).intValue()
                            &&((Number)second.get("remaining")).intValue()>=0
                            &&((Number)second.get("expandedNodes")).intValue()<=((Number)first.get("limit")).intValue(),
                            "DUAL_STAIR_INVALID missing same admission, live target, lower detour or shared original work");
                    c.assertTrue(actor.isOnGround()&&crowd[0].isAlive()&&!crowd[0].isAiDisabled()
                            &&crowd[0].getTarget()==player
                            &&actor.getBoundingBox().expand(8).intersects(crowd[0].getBoundingBox())
                            &&c.getWorld().getBlockState(source.down()).isOf(Blocks.STONE)
                            &&c.getWorld().getBlockState(preferred).isAir()&&c.getWorld().getBlockState(alternate).isAir()
                            &&actor.getBuildBlocksAvailable()==materials[0],
                            "DUAL_STAIR_INVALID missing grounded natural support, live demand, or unpaid blocks");
                    var coord=com.branrod.crossednomad.util.CrossedTerrainCoordinator.class;
                    c.assertTrue(com.branrod.crossednomad.util.CrossedTerrainCoordinator.shouldYieldToSharedRoute(actor,player.getBlockPos(),targetId)
                            &&!com.branrod.crossednomad.util.CrossedTerrainCoordinator.independentCertifiedStairStep(actor,source,preferred,preferred.up(),player.getBlockPos(),targetId)
                            &&com.branrod.crossednomad.util.CrossedTerrainCoordinator.independentCertifiedStairStep(actor,source,alternate,alternate.up(),player.getBlockPos(),targetId)
                            &&sameYieldLease(lease,actualYieldLease(c,owner))
                            &&ownerId.equals(callStairFixtureMethod(lease,"owner"))&&targetId.equals(callStairFixtureMethod(lease,"objectiveToken")),
                            "DUAL_STAIR_INVALID exact actual coordinator preflight does not distinguish the two proofs");
                    c.assertTrue(readStairFixtureField(goal,"pendingAction")==null
                            &&!Boolean.TRUE.equals(readStairFixtureField(goal,"plannedRouteReserved"))
                            &&actualYieldLease(c,actor)==null&&actor.getNavigation().isIdle()&&travel[0]>=.25,
                            "DUAL_STAIR_INVALID genuine first-choice yield not established");
                    CrossedNomad.LOGGER.info("DUAL_STAIR_QUALIFIED_RED tick={} owner={} candidate={} lease={} first={} alternate={} result={} travel={}",tick,ownerId,candidateId[0],lease,first,second,result.getFirst(),travel[0]);
                    c.throwGameTestException("DUAL_STAIR_QUALIFIED_RED: one admitted budget proved both crown shapes; selected conflicting first action discarded independent alternate");
                }
            }
            priorLease[0]=lease;
            // Keep the same lateral cell; real continuous movement only along
            // the wall normal. No target or actor teleport after spawn.
            player.move(MovementType.SELF,new Vec3d(0,-.08,tick%20<10?.025:-.025));
            travel[0]+=player.getPos().distanceTo(previous[1]);previous[1]=player.getPos();
            if(tick%10==0)CrossedNomad.LOGGER.info("DUAL_STAIR_TRACE tick={} ownerLease={} owner={} candidate={} crowd={} target={}",tick,lease,owner.getTraversalGoal().getDebugStateKey(),candidate[0]==null?"not spawned":candidate[0].getTraversalGoal().getDebugStateKey(),crowd[0]==null?"none":crowd[0].getPos(),player.getPos());
            if(tick>=80)c.throwGameTestException("DUAL_STAIR_INVALID no simultaneous actual complete dual proof with live ownership and fresh FAILED");
        });
    }

    /**
     * Separate real placement contention regression. A follower enters an already
     * initialized support during the last tick of the ordinary windup. It is not
     * a forced route, claim, permit or action: the builder must obtain all of those
     * autonomously before the second physical body is introduced.
     */
    @GameTest(templateName = ARENA, batchId = "p43_late_step_clearable_body",
            tickLimit = 180, required = true)
    public void namedRetainsInitializedStepForBriefClearableCrewContention(TestContext c) {
        runLateStepBody(c, false);
    }

    @GameTest(templateName = ARENA, batchId = "p43_late_step_hard_body",
            tickLimit = 120, required = true)
    public void namedCannotPlaceInitializedStepThroughNonclearableBody(TestContext c) {
        runLateStepBody(c, true);
    }

    private void runLateStepBody(TestContext c, boolean hard) {
        for (int x=1;x<=30;x++) for (int z=2;z<=13;z++) {
            c.setBlockState(new BlockPos(x,0,z),Blocks.BEDROCK);
            c.setBlockState(new BlockPos(x,1,z),Blocks.STONE);
            for(int y=2;y<=9;y++) c.setBlockState(new BlockPos(x,y,z),Blocks.AIR);
        }
        for(int x=6;x<=30;x++) for(int z=6;z<=13;z++) for(int y=2;y<=8;y++)
            c.setBlockState(new BlockPos(x,y,z),Blocks.BEDROCK);
        PlayerEntity runner=c.createMockPlayer(GameMode.SURVIVAL);
        runner.refreshPositionAndAngles(c.getAbsolute(new Vec3d(20.5,9,12.5)),0,0);
        runner.setInvulnerable(true);runner.setOnGround(true);
        NamedCrewCrossedEntity builder=spawn(c,new BlockPos(5,2,6),runner);
        builder.addCommandTag("crossed_nomad.terrain_debug");
        builder.addCommandTag(LateStepPlacementReceipt.TAG);
        var goal=builder.getTraversalGoal();
        Object executor=readStairFixtureField(readStairFixtureField(goal,"construction"),"executor");
        UUID builderId=builder.getUuid(),runnerId=runner.getUuid();
        LateStepPlacementReceipt.clear(builderId);
        BlockPos support=c.getAbsolutePos(new BlockPos(5,2,7));
        var box=new net.minecraft.util.math.Box(support);
        int material=builder.getBuildBlocksAvailable();
        NamedCrewCrossedEntity[] follower={null};
        UUID[] followerId={null};
        int[] introduced={-1}, generation={-1}, progressAtEntry={-1}, duration={-1}, waiting={0};
        long[] sequence={-1};
        Object[] selected={null};
        boolean[] left={false}, sawLiveFailure={false}, committed={false};
        Vec3d[] previous={builder.getPos(),runner.getPos(),null};
        double[] travel={0};
        c.runAtEveryTick(()->{
            int tick=(int)c.getTick();
            runner.move(MovementType.SELF,new Vec3d(tick%100<50?.055:-.055,-.08,0));
            travel[0]+=runner.getPos().distanceTo(previous[1]);previous[1]=runner.getPos();
            c.assertTrue(builder.isAlive()&&builder.getUuid().equals(builderId)&&builder.getTarget()==runner
                            &&runner.isAlive()&&runner.getUuid().equals(runnerId)&&runner.isOnGround()
                            &&builder.getPos().distanceTo(previous[0])<=1.15
                            &&!c.getWorld().getBlockCollisions(builder,builder.getBoundingBox().contract(.015)).iterator().hasNext(),
                    "INVALID_LATE_STEP_PHYSICS");
            previous[0]=builder.getPos();
            Object action=readStairFixtureField(goal,"pendingAction");
            Object lease=actualYieldLease(c,builder);
            int progress=(Integer)readStairFixtureField(executor,"actionTicks");
            int total=(Integer)readStairFixtureField(executor,"requiredActionTicks");
            int gen=(Integer)readStairFixtureField(executor,"actionStateGeneration");
            int index=(Integer)readStairFixtureField(executor,"actionIndex");
            long fresh=(Long)readStairFixtureField(goal,"lastFreshProbeAt");
            long executed=(Long)readStairFixtureField(executor,"lastTerrainTickAt");
            boolean failed="FAILED".equals(String.valueOf(readStairFixtureField(goal,"lastProbe")));
            boolean exact=action!=null&&"PLACE_STEP".equals(String.valueOf(callStairFixtureMethod(action,"type")))
                    &&support.equals(callStairFixtureMethod(action,"blockPos"));
            if(introduced[0]<0 && exact && lease!=null && failed && fresh==executed
                    && builder.isOnGround() && !builder.getBoundingBox().intersects(box)
                    && (Integer)readStairFixtureField(executor,"initializedActionIndex")==index
                    && (Integer)readStairFixtureField(executor,"claimedActionIndex")==index
                    && total>1 && progress==total-1
                    && c.getWorld().getBlockState(support).isAir()) {
                c.assertTrue(support.equals(callStairFixtureMethod(lease,"actionBlock"))
                                &&runnerId.equals(callStairFixtureMethod(lease,"objectiveToken"))
                                &&builderId.equals(callStairFixtureMethod(lease,"owner")),
                        "INVALID_LATE_STEP_LEASE");
                selected[0]=action;sequence[0]=((Number)callStairFixtureMethod(lease,"sequence")).longValue();
                generation[0]=gen;progressAtEntry[0]=progress;duration[0]=total;
                follower[0]=spawn(c,new BlockPos(4,2,7),runner);
                emptyMaterial(follower[0]);
                if(hard) follower[0].setAiDisabled(true);
                followerId[0]=follower[0].getUuid();
                Vec3d before=follower[0].getPos();
                follower[0].move(MovementType.SELF,new Vec3d(.28,-.08,0));
                previous[2]=follower[0].getPos();
                c.assertTrue(follower[0].getPos().distanceTo(before)<=.35
                                &&follower[0].isOnGround()&&follower[0].getBoundingBox().intersects(box)
                                // Edge of the support cell, not the future raised stand body.
                                &&follower[0].getBoundingBox().maxX<support.getX()+.2D
                                &&!follower[0].getBoundingBox().intersects(builder.getBoundingBox())
                                &&!follower[0].getTraversalGoal().hasPendingConstruction(),
                        "INVALID_LATE_STEP_ENTRY");
                introduced[0]=tick;
                CrossedNomad.LOGGER.info("LATE_STEP_ARM hard={} tick={} generation={} sequence={} progress={}/{} fresh={} actor={} follower={}",
                        hard,tick,gen,sequence[0],progress,total,fresh,builderId,followerId[0]);
                return;
            }
            if(introduced[0]<0) {
                if(tick>=90)c.throwGameTestException("INVALID_LATE_STEP_NO_AUTONOMOUS_INITIALIZED_ACTION");
                return;
            }
            var body=follower[0];
            c.assertTrue(body.isAlive()&&body.getUuid().equals(followerId[0])&&body.getTarget()==runner
                            &&body.getPos().distanceTo(previous[2])<=1.15&&body.getBuildBlocksAvailable()==0
                            &&!c.getWorld().getBlockCollisions(body,body.getBoundingBox().contract(.015)).iterator().hasNext(),
                    "INVALID_LATE_STEP_FOLLOWER_PHYSICS");
            previous[2]=body.getPos();
            boolean intersects=body.getBoundingBox().intersects(box);
            boolean placed=c.getWorld().getBlockState(support).isOf(Blocks.COBBLESTONE);
            boolean retained=exact && action.equals(selected[0]) && gen==generation[0]
                    &&lease!=null&&sequence[0]==((Number)callStairFixtureMethod(lease,"sequence")).longValue();
            String invalidation=String.valueOf(readStairFixtureField(executor,"lastInvalidation"));
            long invalidatedAt=(Long)readStairFixtureField(executor,"lastInvalidationAt");
            c.assertTrue(!intersects||!placed,"LATE_STEP_RED placed through real body");
            var receipt=LateStepPlacementReceipt.latest(builderId);
            boolean exactGate=receipt!=null&&receipt.matches(builderId,runnerId,support,
                    generation[0],sequence[0],duration[0]);
            boolean failedGate=exactGate&&receipt.stateAllowed()&&!receipt.finalAllowed()
                    &&receipt.material()==material&&invalidatedAt==receipt.tick()
                    &&"POLICY_CHANGED".equals(invalidation)&&!retained;
            if(intersects) {
                c.assertTrue(builder.getBuildBlocksAvailable()==material,"LATE_STEP_RED payment while occupied");
                if(!hard && failedGate && receipt.clearableOnly(followerId[0])) {
                    CrossedNomad.LOGGER.info("LATE_STEP_RED tick={} entered={} priorGeneration={} newGeneration={} priorSequence={} fresh={} invalidation={} progressAtEntry={}/{} actor={} follower={}",
                            tick,introduced[0],generation[0],gen,sequence[0],fresh,invalidation,progressAtEntry[0],duration[0],builderId,followerId[0]);
                    c.throwGameTestException("LATE_STEP_RED exact initialized claim abandoned for brief same-target grounded crew occupancy");
                }
                if(!hard&&retained&&failed&&fresh==executed
                        &&(Long)readStairFixtureField(executor,"placementClearanceExpiresAt")>=executed)waiting[0]++;
                if(hard&&failedGate&&!receipt.clearableOnly(followerId[0])
                        &&receipt.bodies().stream().anyMatch(b -> b.id().equals(followerId[0])&&!b.enabled()))
                    sawLiveFailure[0]=true;
            } else if(!left[0]) {
                left[0]=true;
                CrossedNomad.LOGGER.info("LATE_STEP_VACATED hard={} tick={} entered={} wait={} retained={}",
                        hard,tick,introduced[0],waiting[0],retained);
            }
            if(!hard && !committed[0] && placed) {
                c.assertTrue(left[0]&&waiting[0]>0&&builder.getBuildBlocksAvailable()==material-1
                                &&exactGate&&receipt.finalAllowed()&&receipt.stateAllowed()&&receipt.bodies().isEmpty()
                                &&!receipt.ownOverlap()&&receipt.tick()==executed&&receipt.material()==material,
                        "INVALID_LATE_STEP_SUCCESS missing actual retained wait/payment/permit");
                committed[0]=true;
                CrossedNomad.LOGGER.info("LATE_STEP_COMMIT tick={} generation={} fresh={} duration={} wait={}",
                        tick,gen,fresh,duration[0],waiting[0]);
            }
            if(!hard&&committed[0]&&builder.isOnGround()&&builder.getBlockPos().equals(support.up())) {
                c.assertTrue(travel[0]>=.25,"INVALID_LATE_STEP_RUNNER");
                CrossedNomad.LOGGER.info("LATE_STEP_PASS tick={} entered={} wait={} travel={}",tick,introduced[0],waiting[0],travel[0]);
                LateStepPlacementReceipt.clear(builderId);builder.discard();body.discard();runner.discard();c.complete();return;
            }
            if(hard&&tick-introduced[0]>=10) {
                c.assertTrue(intersects&&sawLiveFailure[0]&&!placed&&builder.getBuildBlocksAvailable()==material,
                        "INVALID_LATE_STEP_HARD_CONTROL");
                CrossedNomad.LOGGER.info("LATE_STEP_HARD_PASS tick={} entered={}",tick,introduced[0]);
                LateStepPlacementReceipt.clear(builderId);builder.discard();body.discard();runner.discard();c.complete();return;
            }
            if(tick-introduced[0]>=80)
                c.throwGameTestException("INVALID_LATE_STEP_NO_QUALIFIED_OUTCOME waiting="+waiting[0]+" left="+left[0]+" retained="+retained+" invalidation="+invalidation);
        });
    }

    private static Object actualYieldLease(TestContext c, NamedCrewCrossedEntity actor) {
        try {
            var coordinator = Class.forName("com.branrod.crossednomad.util.CrossedTerrainCoordinator");
            var f = coordinator.getDeclaredField("SERVER_STATES"); f.setAccessible(true);
            Object server = ((java.util.Map<?,?>)f.get(null)).get(c.getWorld().getServer());
            if (server == null) return null;
            Object dimension = callStairFixtureMethod(server,"findDimension",
                    new Class<?>[]{net.minecraft.registry.RegistryKey.class},c.getWorld().getRegistryKey());
            return dimension == null ? null : callStairFixtureMethod(dimension,"route",
                    new Class<?>[]{UUID.class},actor.getUuid());
        } catch (ReflectiveOperationException ex) { throw new AssertionError(ex); }
    }

    private static boolean sameYieldLease(Object first, Object second) {
        if (first == null || second == null) return false;
        for (String key : List.of("owner","sequence","actionType","actionBlock","standCell","corridorCells","corridorRadius"))
            if (!callStairFixtureMethod(first,key).equals(callStairFixtureMethod(second,key))) return false;
        return true;
    }

    /** A real loaded shared rise must count as MOVE without payment. */
    @GameTest(templateName = ARENA, batchId = "p43_mixed_shared_stair_certificate",
            tickLimit = 40, required = true)
    public void namedCertifiesExistingSharedRiseAndRemainingPaidStep(TestContext c) {
        for (int x = 1; x <= 30; x++) for (int z = 2; z <= 13; z++) {
            c.setBlockState(new BlockPos(x, 0, z), Blocks.BEDROCK);
            c.setBlockState(new BlockPos(x, 1, z), Blocks.STONE);
            for (int y = 2; y <= 8; y++) c.setBlockState(new BlockPos(x, y, z), Blocks.AIR);
        }
        for (int x = 6; x <= 30; x++) for (int z = 5; z <= 13; z++)
            for (int y = 2; y <= 4; y++) c.setBlockState(new BlockPos(x, y, z), Blocks.BEDROCK);
        c.setBlockState(new BlockPos(5, 2, 7), Blocks.COBBLESTONE);
        PlayerEntity player = c.createMockPlayer(GameMode.SURVIVAL);
        player.refreshPositionAndAngles(c.getAbsolute(new Vec3d(20.5, 5, 10.5)), 0, 0);
        player.setInvulnerable(true);
        player.setOnGround(true);
        NamedCrewCrossedEntity builder = spawn(c, new BlockPos(5, 2, 6), player);
        var next = new com.branrod.crossednomad.entity.ai.TraversalObjective(
                com.branrod.crossednomad.entity.ai.TraversalObjective.Kind.PURSUIT,
                player.getUuid(), c.getWorld().getRegistryKey(), player.getBlockPos(), player,
                1.0D, 2.0D, false);
        BlockPos existing = c.getAbsolutePos(new BlockPos(5, 2, 7));
        BlockPos missing = c.getAbsolutePos(new BlockPos(5, 3, 8));
        BlockPos detour = c.getAbsolutePos(new BlockPos(20, 2, 3));
        int material = builder.getBuildBlocksAvailable();
        Object plan = inspectStairFixtureCertificate(builder, next, detour,
                net.minecraft.util.math.Direction.EAST, net.minecraft.util.math.Direction.SOUTH);
        c.assertTrue(missing.equals(firstStairFixtureMutation(plan)),
                "mixed certificate must reuse existing rise before the next mutation");
        List<?> actions = (List<?>) callStairFixtureMethod(plan, "actions");
        c.assertTrue("MOVE".equals(String.valueOf(callStairFixtureMethod(actions.getFirst(), "type")))
                && existing.up().equals(callStairFixtureMethod(actions.getFirst(), "standPos")),
                "first segment must be a real supported move, not attempted placement");
        c.assertTrue(builder.getBuildBlocksAvailable() == material
                && c.getWorld().getBlockState(existing).isOf(Blocks.COBBLESTONE)
                && c.getWorld().getBlockState(missing).isAir(),
                "read-only certificate cannot pay or mutate");
        CrossedNomad.LOGGER.info("P43_MIXED_STAIR_CERTIFICATE_PASS existing={} missing={}", existing, missing);
        builder.discard();
        player.discard();
        c.complete();
    }

    private static Object readStairFixtureField(Object owner, String name) {
        try {
            var field = owner.getClass().getDeclaredField(name);
            field.setAccessible(true);
            return field.get(owner);
        } catch (ReflectiveOperationException exception) {
            throw new IllegalStateException("Cannot inspect actual stair witness", exception);
        }
    }

    private static Object callStairFixtureMethod(Object owner, String name) {
        return callStairFixtureMethod(owner, name, new Class<?>[0]);
    }

    private static Object callStairFixtureMethod(Object owner, String name,
            Class<?>[] types, Object... arguments) {
        try {
            var method = owner.getClass().getDeclaredMethod(name, types);
            method.setAccessible(true);
            return method.invoke(owner, arguments);
        } catch (ReflectiveOperationException exception) {
            throw new IllegalStateException("Cannot inspect actual stair proof: " + name, exception);
        }
    }

    private static Object inspectStairFixtureCertificate(NamedCrewCrossedEntity builder,
            com.branrod.crossednomad.entity.ai.TraversalObjective next, BlockPos detour,
            net.minecraft.util.math.Direction face, net.minecraft.util.math.Direction side) {
        try {
            var planner = Class.forName("com.branrod.crossednomad.entity.ai.CrossedTerrainPlanner");
            var method = planner.getDeclaredMethod("certifyFrontWallTopOut",
                    com.branrod.crossednomad.entity.Crossed.class, BlockPos.class, BlockPos.class,
                    java.util.Set.class, double.class, net.minecraft.util.math.Direction.class,
                    net.minecraft.util.math.Direction.class);
            method.setAccessible(true);
            return ((java.util.Optional<?>) method.invoke(null, builder, next.position(), detour,
                    java.util.Set.of(), next.arrivalDistanceSquared(), face, side)).orElse(null);
        } catch (ReflectiveOperationException exception) {
            throw new IllegalStateException("Cannot inspect independent live stair certificate", exception);
        }
    }

    private static BlockPos firstStairFixtureMutation(Object plan) {
        if (plan == null) return null;
        for (Object action : (List<?>) callStairFixtureMethod(plan, "actions")) {
            if ("PLACE_STEP".equals(String.valueOf(callStairFixtureMethod(action, "type"))))
                return (BlockPos) callStairFixtureMethod(action, "blockPos");
        }
        return null;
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
