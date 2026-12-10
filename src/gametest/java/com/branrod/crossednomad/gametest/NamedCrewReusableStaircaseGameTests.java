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

    /** Occupied support clearance is real executor waiting, not artificial
     * placement windup. All original lower bodies have their normal AI. */
    @GameTest(templateName = ARENA, batchId = "w11_reserved_step_clearance_crowd_gate",
            tickLimit = 220, required = true)
    public void namedClaimedOccupiedStepClearsCrowdWithoutYieldingItsWork(TestContext c) {
        for(int x=1;x<=30;x++)for(int z=1;z<=14;z++){
            c.setBlockState(new BlockPos(x,0,z),Blocks.BEDROCK);
            c.setBlockState(new BlockPos(x,1,z),Blocks.STONE);
            for(int y=2;y<=10;y++)c.setBlockState(new BlockPos(x,y,z),Blocks.AIR);
        }
        for(int x=6;x<=30;x++)for(int z=6;z<=13;z++)for(int y=2;y<=8;y++)
            c.setBlockState(new BlockPos(x,y,z),Blocks.BEDROCK);
        c.setBlockState(new BlockPos(5,2,6),Blocks.COBBLESTONE);
        // A real lower corridor opens to the south; no artificial containment
        // timer or scripted movement. The upper stair remains unmodified.
        for(int z=7;z<=10;z++)for(int y=2;y<=3;y++)
            c.setBlockState(new BlockPos(4,y,z),Blocks.BEDROCK);
        for(BlockPos p:List.of(new BlockPos(5,2,5),new BlockPos(7,2,5),new BlockPos(6,2,4)))
            for(int y=0;y<3;y++)c.setBlockState(p.up(y),Blocks.BEDROCK);
        PlayerEntity player=c.createMockPlayer(GameMode.SURVIVAL);
        player.refreshPositionAndAngles(c.getAbsolute(new Vec3d(28.5,9,10.5)),0,0);
        player.setInvulnerable(true);player.setOnGround(true);
        NamedCrewCrossedEntity owner=spawn(c,new BlockPos(5,3,6),player);
        owner.refreshPositionAndAngles(c.getAbsolute(new Vec3d(5.69,3,6.31)),0,0);
        owner.setOnGround(true);owner.addCommandTag("crossed_nomad.terrain_debug");
        var goal=owner.getTraversalGoal();
        Object executor=readStairFixtureField(readStairFixtureField(goal,"construction"),"executor");
        UUID ownerId=owner.getUuid(),playerId=player.getUuid();
        BlockPos source=c.getAbsolutePos(new BlockPos(5,3,6));
        BlockPos support=c.getAbsolutePos(new BlockPos(5,3,7)),stand=support.up();
        var supportBox=new net.minecraft.util.math.Box(support);
        int material=owner.getBuildBlocksAvailable();
        // Initial ordinary co-pursuers crowd the real lower approach before
        // the owner's autonomous certificate; each can move itself.
        List<NamedCrewCrossedEntity> occupants=new java.util.ArrayList<>();
        for(double z:new double[]{7.32,7.94,8.56,9.18,9.80,10.42}){
            var other=spawn(c,new BlockPos(5,2,(int)z),player);
            other.refreshPositionAndAngles(c.getAbsolute(new Vec3d(5.5,2,z)),0,0);
            other.setOnGround(true);emptyMaterial(other);occupants.add(other);
        }
        var ahead=spawn(c,new BlockPos(6,2,5),player);
        ahead.refreshPositionAndAngles(c.getAbsolute(new Vec3d(6.35,2,5.55)),0,0);
        ahead.setOnGround(true);emptyMaterial(ahead);
        List<NamedCrewCrossedEntity> followers=new java.util.ArrayList<>(occupants);followers.add(ahead);
        // Validate actual spawn geometry before the first natural movement tick.
        // No body starts inside the existing tread or another original body.
        for(int i=0;i<followers.size();i++){
            var other=followers.get(i);
            boolean terrainClear=!c.getWorld().getBlockCollisions(other,other.getBoundingBox().contract(.015)).iterator().hasNext();
            boolean bodyClear=!other.getBoundingBox().intersects(owner.getBoundingBox());
            for(int j=0;j<followers.size();j++)if(i!=j)
                bodyClear&=!other.getBoundingBox().intersects(followers.get(j).getBoundingBox());
            CrossedNomad.LOGGER.info("STEP_CLEARANCE_SPAWN i={} pos={} body={} alive={} target={} ai={} terrainClear={} bodyClear={} occupiedSupport={}",
                    i,other.getPos(),other.getBoundingBox(),other.isAlive(),other.getTarget()==player,!other.isAiDisabled(),
                    terrainClear,bodyClear,other.getBoundingBox().intersects(supportBox));
            c.assertTrue(terrainClear&&bodyClear,"STEP_CLEARANCE_FIXTURE_INVALID initial spawn geometry "+i);
        }
        var ids=followers.stream().map(NamedCrewCrossedEntity::getUuid).toList();
        Vec3d[] prior=followers.stream().map(NamedCrewCrossedEntity::getPos).toArray(Vec3d[]::new);
        Vec3d[] prev={owner.getPos(),player.getPos()};
        double[] travel={0};
        Object[] original={null};
        long[] planAt={Long.MIN_VALUE},clearanceSequence={Long.MIN_VALUE};
        int[] reserved={-1},waitFrames={0},freshWait={0},paidAt={-1},firstClearance={-1};
        boolean[] naturalClearance={false};
        c.runAtEveryTick(()->{
            int tick=(int)c.getTick();long now=c.getWorld().getTime();
            c.assertTrue(owner.isAlive()&&owner.getUuid().equals(ownerId)&&owner.getTarget()==player
                    &&player.isAlive()&&player.getUuid().equals(playerId)&&player.isOnGround()
                    &&owner.getPos().distanceTo(prev[0])<=1.15
                    &&!c.getWorld().getBlockCollisions(owner,owner.getBoundingBox().contract(.015)).iterator().hasNext(),
                    "STEP_CLEARANCE_FIXTURE_INVALID original owner/runner physics");
            prev[0]=owner.getPos();
            for(int i=0;i<followers.size();i++){
                var other=followers.get(i);
                boolean alive=other.isAlive(),identity=other.getUuid().equals(ids.get(i));
                boolean target=other.getTarget()==player,ai=!other.isAiDisabled();
                double displacement=other.getPos().distanceTo(prior[i]);
                boolean terrainClear=!c.getWorld().getBlockCollisions(other,other.getBoundingBox().contract(.015)).iterator().hasNext();
                boolean valid=alive&&identity&&target&&ai&&displacement<=1.15&&terrainClear;
                if(tick<=2||!valid)CrossedNomad.LOGGER.info(
                        "STEP_CLEARANCE_PHYSICS tick={} i={} alive={} identity={} target={} ai={} displacement={} terrainClear={} grounded={} pos={} previous={} body={}",
                        tick,i,alive,identity,target,ai,displacement,terrainClear,other.isOnGround(),other.getPos(),prior[i],other.getBoundingBox());
                c.assertTrue(valid,"STEP_CLEARANCE_FIXTURE_INVALID original lower actor physics "+i
                        +" alive="+alive+" identity="+identity+" target="+target+" ai="+ai
                        +" displacement="+displacement+" terrainClear="+terrainClear);
                prior[i]=other.getPos();
            }
            Object pending=readStairFixtureField(goal,"pendingAction");
            boolean lease=Boolean.TRUE.equals(readStairFixtureField(goal,"plannedRouteReserved"));
            boolean paid=c.getWorld().getBlockState(support).isOf(Blocks.COBBLESTONE);
            var overlapping=occupants.stream().filter(a->a.getBoundingBox().intersects(supportBox)).toList();
            if(reserved[0]<0&&pending!=null&&lease&&!paid&&owner.isOnGround()
                    &&owner.getBlockPos().equals(source)&&readStairFixtureField(goal,"frontWallStair")!=null
                    &&"PLACE_STEP".equals(String.valueOf(callStairFixtureMethod(pending,"type")))
                    &&source.equals(callStairFixtureMethod(pending,"sourcePos"))
                    &&support.equals(callStairFixtureMethod(pending,"blockPos"))
                    &&stand.equals(callStairFixtureMethod(pending,"standPos"))){
                c.assertTrue(owner.getBuildBlocksAvailable()==material&&!overlapping.isEmpty(),
                        "STEP_CLEARANCE_FIXTURE_INVALID exact reservation lacks real unpaid occupied support");
                reserved[0]=tick;original[0]=pending;planAt[0]=(Long)readStairFixtureField(goal,"pendingActionPlannedAt");
                CrossedNomad.LOGGER.info("STEP_CLEARANCE_RESERVED tick={} action={} occupants={} owner={}",tick,pending,overlapping.size(),owner.getPos());
            }
            if(reserved[0]>=0){
                boolean same=lease&&original[0].equals(pending)&&planAt[0]==(Long)readStairFixtureField(goal,"pendingActionPlannedAt");
                long yield=(Long)readStairFixtureField(goal,"crowdYieldUntil");
                long lastFresh=(Long)readStairFixtureField(goal,"lastFreshProbeAt");
                int claimed=(Integer)readStairFixtureField(executor,"claimedActionIndex");
                int initialized=(Integer)readStairFixtureField(executor,"initializedActionIndex");
                long clearanceUntil=(Long)readStairFixtureField(executor,"placementClearanceExpiresAt");
                Vec3d toPlayer=player.getPos().subtract(owner.getPos()),toAhead=ahead.getPos().subtract(owner.getPos());
                boolean blocker=ahead.isOnGround()&&ahead.getY()<owner.getY()-.5
                        &&!ahead.isTerrainModificationActive()&&!ahead.getTraversalGoal().hasPendingConstruction()
                        &&owner.squaredDistanceTo(ahead)<=2.25D
                        &&ahead.squaredDistanceTo(player)+.01<owner.squaredDistanceTo(player)
                        &&toPlayer.x*toAhead.x+toPlayer.z*toAhead.z>=0
                        &&owner.isInConstrictedPassageToward(player)&&ahead.isInConstrictedPassageToward(player)
                        &&!ahead.getBoundingBox().intersects(supportBox)
                        &&!ahead.getBoundingBox().intersects(new net.minecraft.util.math.Box(stand).stretch(0,1,0));
                boolean realClearance=false;
                for(var body:overlapping){
                    var clear=com.branrod.crossednomad.util.CrossedTerrainCoordinator.findPillarClearance(body);
                    if(clear!=null&&ownerId.equals(clear.owner())&&support.equals(clear.base())){
                        if(clearanceSequence[0]==Long.MIN_VALUE)clearanceSequence[0]=clear.sequence();
                        realClearance|=clearanceSequence[0]==clear.sequence();
                    }
                }
                boolean waiting=same&&!paid&&owner.isOnGround()&&owner.getBlockPos().equals(source)
                        &&claimed>=0&&initialized!=claimed&&clearanceUntil>=now&&realClearance
                        &&!overlapping.isEmpty()&&overlapping.stream().allMatch(a->a.isOnGround()&&!a.getTraversalGoal().hasPendingConstruction());
                if(waiting&&blocker){
                    if(firstClearance[0]<0)firstClearance[0]=tick;
                    waitFrames[0]++;
                    if(lastFresh==now&&"FAILED".equals(String.valueOf(readStairFixtureField(goal,"lastProbe"))))freshWait[0]++;
                    if(yield>now&&lastFresh<now&&waitFrames[0]>=9&&freshWait[0]>=8){
                        CrossedNomad.LOGGER.info("STEP_CLEARANCE_QUALIFIED_RED tick={} wait={} fresh={} claim={} clearanceUntil={} yield={} lastFresh={} now={} occupants={}",
                                tick,waitFrames[0],freshWait[0],claimed,clearanceUntil,yield,lastFresh,now,overlapping.size());
                        c.throwGameTestException("STEP_CLEARANCE_RED actual claimed occupied-support clearance lost fresh authorization to ordinary ahead follower");
                    }
                }
                if(firstClearance[0]>=0&&overlapping.isEmpty())naturalClearance[0]=true;
                if(tick%5==0||yield>now||paid)CrossedNomad.LOGGER.info("STEP_CLEARANCE_TRACE tick={} same={} blocker={} waiting={} realClaim={} occupied={} wait={} fresh={} claim={} init={} yield={} lastFresh={} now={} paid={} owner={} ahead={} state={}",
                        tick,same,blocker,waiting,realClearance,overlapping.size(),waitFrames[0],freshWait[0],claimed,initialized,yield,lastFresh,now,paid,owner.getPos(),ahead.getPos(),goal.getDebugStateKey());
                if(paid&&paidAt[0]<0){
                    c.assertTrue(naturalClearance[0]&&waitFrames[0]>=9&&freshWait[0]>=8
                            &&overlapping.isEmpty()&&owner.getBuildBlocksAvailable()==material-1
                            &&lastFresh==now&&"FAILED".equals(String.valueOf(readStairFixtureField(goal,"lastProbe"))),
                            "STEP_CLEARANCE_FIXTURE_INVALID no sustained actual clearance wait or exact fresh paid placement");
                    paidAt[0]=tick;
                }
                if(paidAt[0]>=0&&owner.isOnGround()&&owner.getBlockPos().equals(stand)){
                    c.assertTrue(travel[0]>=.25&&owner.getBuildBlocksAvailable()==material-1,
                            "STEP_CLEARANCE_FIXTURE_INVALID physical landing/runner/debit");
                    CrossedNomad.LOGGER.info("STEP_CLEARANCE_PASS tick={} reserved={} firstWait={} paid={} wait={} fresh={}",
                            tick,reserved[0],firstClearance[0],paidAt[0],waitFrames[0],freshWait[0]);
                    owner.discard();followers.forEach(NamedCrewCrossedEntity::discard);player.discard();c.complete();return;
                }
            }
            player.move(MovementType.SELF,new Vec3d(tick%20<10?.025:-.025,-.08,0));
            travel[0]+=player.getPos().distanceTo(prev[1]);prev[1]=player.getPos();
            if(tick%10==0&&reserved[0]<0)CrossedNomad.LOGGER.info("STEP_CLEARANCE_SEARCH tick={} occupants={} owner={} state={}",tick,overlapping.size(),owner.getPos(),goal.getDebugStateKey());
            if(tick>=190)c.throwGameTestException("STEP_CLEARANCE_FIXTURE_INVALID no qualified actual clearance outcome reserved="+reserved[0]
                    +" wait="+waitFrames[0]+" fresh="+freshWait[0]+" paid="+paidAt[0]+" "+goal.getDebugStateKey());
        });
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
