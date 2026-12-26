package com.branrod.crossednomad.gametest;

import com.branrod.crossednomad.CrossedNomad;
import com.branrod.crossednomad.entity.NamedCrewCrossedEntity;
import com.branrod.crossednomad.entity.ai.CrossedGroundMoveControl;
import com.branrod.crossednomad.registry.ModEntities;
import com.branrod.crossednomad.util.CrossedNavigationRequest;
import com.branrod.crossednomad.util.CrossedTerrainCoordinator;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.block.Blocks;
import net.minecraft.entity.MovementType;
import net.minecraft.entity.ai.pathing.Path;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.test.GameTest;
import net.minecraft.test.TestContext;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.GameMode;
import java.util.Map;
import java.util.UUID;

/**
 * Reduced four-actor natural open-bank observation. Same shallow ramp and
 * moving Survival input as the integrated solitary observation, but real
 * simultaneous swimmers, normal pushes, and production shared claims.
 * Never set actor velocity/position after spawn or request extra probes,
 * planner admissions, ownership checks that clean up coordinator state,
 * or injected claims. Read the actual coordinator ledger without mutation.
 */
public final class NamedCrewMultiWaterBankObservationGameTests implements FabricGameTest {
    private static final int N = 4;
    private static final int READY_LIMIT = 360;
    private static final int PHYSICAL_LIMIT = 340;
    private static final BlockPos ORIGIN = new BlockPos(192,71,192);
    private static final Vec3d OFFSET = Vec3d.of(ORIGIN);

    private record Claim(BlockPos block, BlockPos stand, long expires, long sequence, String type) {
        boolean conflicts(BlockPos b, BlockPos s) {
            return b != null && s != null && (block.equals(b) || stand.equals(s)
                    || block.equals(s) || stand.equals(b));
        }
    }

    private record Receipt(boolean live, boolean ticking, boolean wet, boolean swim, boolean ground,
            boolean support, boolean exit, boolean nativePath, boolean fresh, boolean failed,
            Object plan, int index, int initialized, int claimed, long claimWait, long obstacleWait,
            BlockPos source, BlockPos block, BlockPos stand, Object invalid, long invalidAt,
            Object decision, Claim claim, Vec3d position, Vec3d step, Vec3d aim,
            long probeCount, long request, long owned, Path path) {}

    private static final class Actor {
        final NamedCrewCrossedEntity named;
        final int budget;
        Vec3d previous;
        int age;
        long probes;
        boolean swam;
        int groundedAt=-1, settledAt=-1, passageAt=-1, nativeAt=-1;
        int dryTicks, nativeTicks, fresh, failed, rewet, waits, exactWaits, clearWaits;
        int overlappingClaims, maxClearStill, clearStill, maxDryStill, dryStill, lostNativeFresh;
        int qualifiedReleases, releaseWaitTicks, maxReleaseWait, pendingRelease=-1;
        boolean previousExactWait, previousNative;
        double dryTravel;
        Actor(NamedCrewCrossedEntity named) {
            this.named=named;
            budget=named.getBuildBlocksAvailable();
            previous=named.getPos();
            age=named.age;
            probes=named.getTraversalGoal().getFreshProbeCount();
        }
    }

    @GameTest(templateName="crossed_nomad_gametest:large_empty",batchId="named_multi_water_bank_observation",
            tickLimit=740,required=true)
    public void observesRealSwimmerContentionAndBankPassage(TestContext c) {
        var world=c.getWorld();
        c.assertTrue(c.getAbsolute(Vec3d.ZERO).squaredDistanceTo(OFFSET)>128*128,
                "MULTI_WATER_INVALID fixed arena overlaps ordinary tests");
        var forced=new java.util.ArrayList<ChunkPos>();
        var actors=new java.util.ArrayList<Actor>();
        PlayerEntity runner=c.createMockPlayer(GameMode.SURVIVAL);
        Runnable cleanup=()->{
            for (Actor a:actors) a.named.discard();
            runner.discard();
            for (ChunkPos chunk:forced) world.setChunkForced(chunk.x,chunk.z,false);
        };
        try {
            for(int x=12;x<=13;x++){
                ChunkPos chunk=new ChunkPos(x,12);
                if(!world.getForcedChunks().contains(chunk.toLong())){
                    world.setChunkForced(chunk.x,chunk.z,true); forced.add(chunk);
                }
                world.getChunk(chunk.x,chunk.z);
            }
            // Identical broad ramp profile to the existing solitary control.
            for(int x=0;x<32;x++) for(int z=0;z<16;z++) for(int y=0;y<16;y++)
                world.setBlockState(ORIGIN.add(x,y,z),Blocks.AIR.getDefaultState(),3);
            for(int x=1;x<=30;x++) for(int z=1;z<=14;z++){
                world.setBlockState(ORIGIN.add(x,1,z),Blocks.STONE.getDefaultState(),3);
                int bottom=x<=10?2:x==11?3:x==12?4:x==13?5:6;
                for(int y=2;y<=5;y++){
                    boolean wall=x==1||z==1||z==14;
                    world.setBlockState(ORIGIN.add(x,y,z),
                            (wall||y<bottom?Blocks.STONE:Blocks.WATER).getDefaultState(),3);
                }
            }
            runner.refreshPositionAndAngles(OFFSET.add(10.5,4.25,7.5),0,0);
            runner.setInvulnerable(true);
            for(int i=0;i<N;i++){
                NamedCrewCrossedEntity n=new NamedCrewCrossedEntity(ModEntities.NAMED_CREW_CROSSED,world);
                GameTestEntityAccess.restoreDefaultGoals(n);
                GameTestEntityAccess.clearTargetGoals(n);
                n.refreshPositionAndAngles(OFFSET.add(4.5+(i/2)*1.1,4.25,6.95+(i%2)*1.1),-90,0);
                n.setPersistent();
                n.refreshBuildBlockBudget();
                n.setTarget(runner);
                n.addCommandTag("crossed_nomad.ground_pursuit_debug");
                n.getTraversalGoal().p43EnableGameTestEvents();
                n.getTraversalGoal().p43EnableSchedulerTrace();
                actors.add(new Actor(n));
                c.assertTrue(world.spawnEntity(n),"MULTI_WATER_INVALID spawn failed");
                CrossedNomad.LOGGER.info("MULTI_WATER_ID slot={} uuid={} pos={}",i,n.getUuid(),n.getPos());
            }
            int[] setup={0},readyStreak={0},elapsed={0};
            long[] previousWorld={world.getTime()};
            boolean[] ready={false},east={true},targetDry={false};
            Vec3d[] priorRunner={runner.getPos()};
            double[] runnerTravel={0};
            c.runAtEveryTick(()->{
                try{
                    long now=world.getTime();
                    boolean clock=now-previousWorld[0]==1;
                    previousWorld[0]=now;
                    Receipt[] rec=new Receipt[N];
                    Map<UUID,Claim> ledger=ledger(world);
                    boolean allReady=clock;
                    for(int i=0;i<N;i++){
                        Actor a=actors.get(i);
                        rec[i]=observe(a,runner,world,now,clock,ledger.get(a.named.getUuid()));
                        Receipt q=rec[i];
                        a.swam|=q.ticking&&q.live&&q.wet&&q.swim&&q.step.length()>.005;
                        allReady&=q.ticking&&q.live&&a.swam&&q.wet&&q.swim;
                        c.assertTrue(q.step.length()<=1.1,"MULTI_WATER_INVALID actor position jump");
                        var goal=a.named.getTraversalGoal();
                        c.assertTrue(a.named.getBuildBlocksAvailable()==a.budget&&!goal.isConstructionActive()
                                &&!goal.isBreachActive()&&!goal.isOpeningActive(),"MULTI_WATER_INVALID natural route mutation");
                        for(var ev:goal.p43DrainGameTestEvents())
                            CrossedNomad.LOGGER.info("MULTI_WATER_PLANNER slot={} world={} event={}",i,now,ev);
                        goal.p43DrainSchedulerTraceEvents();
                    }
                    if(!ready[0]){
                        int t=++setup[0];
                        readyStreak[0]=allReady?readyStreak[0]+1:0;
                        if(readyStreak[0]>=2){
                            ready[0]=true;
                            CrossedNomad.LOGGER.info("MULTI_WATER_READY setup={} world={} all={}",t,now,N);
                        }
                        c.assertTrue(t<READY_LIMIT,"MULTI_WATER_INVALID all four never established actual autonomous swim");
                        return;
                    }
                    int t=++elapsed[0];
                    Vec3d r=runner.getPos().subtract(OFFSET);
                    if(r.x>=28.5)east[0]=false;
                    if(r.x<=20.0)east[0]=true;
                    double dx=r.x<14.5?.23:east[0]?.32:-.22;
                    double dy=r.x<14.5&&r.y<6.05?.14:r.x>=14.5?-.08:0;
                    runner.move(MovementType.SELF,new Vec3d(dx,dy,0));
                    Vec3d runnerStep=runner.getPos().subtract(priorRunner[0]);
                    priorRunner[0]=runner.getPos();
                    c.assertTrue(runnerStep.length()<=1.1,"MULTI_WATER_INVALID runner position jump");
                    boolean runnerGround=runner.isOnGround()&&world.getFluidState(runner.getBlockPos()).isEmpty()
                            &&runner.getX()-OFFSET.x>=14.5;
                    targetDry[0]|=runnerGround;
                    if(targetDry[0])runnerTravel[0]+=Math.hypot(runnerStep.x,runnerStep.z);
                    for(int i=0;i<N;i++){
                        Actor a=actors.get(i);
                        Receipt q=rec[i];
                        c.assertTrue(q.ticking&&q.live,"MULTI_WATER_INVALID actor tick or same target lost slot="+i);
                        boolean exactConflict=false;
                        String blocker="none";
                        boolean nearby=false;
                        for(int j=0;j<N;j++)if(i!=j){
                            Receipt other=rec[j];
                            nearby|=a.named.getBoundingBox().expand(.15,.05,.15)
                                    .intersects(actors.get(j).named.getBoundingBox());
                            if(other.claim!=null&&other.claim.expires>=now&&other.claim.conflicts(q.block,q.stand)){
                                exactConflict=true;blocker=String.valueOf(j);
                                if(q.claim!=null&&q.claim.expires>=now&&q.claim.conflicts(other.claim.block,other.claim.stand))
                                    a.overlappingClaims++;
                            }
                        }
                        boolean waiting=q.exit&&q.claimWait>now&&q.claimed!=q.index;
                        boolean lawful=waiting&&exactConflict;
                        if(waiting)a.waits++;
                        if(lawful)a.exactWaits++;
                        if(waiting&&!exactConflict)a.clearWaits++;
                        if(a.previousExactWait&&!exactConflict){
                            a.pendingRelease=t;
                            a.qualifiedReleases++;
                        }
                        a.previousExactWait=lawful;
                        if(a.pendingRelease>=0){
                            if(!waiting||exactConflict||!q.exit){
                                a.maxReleaseWait=Math.max(a.maxReleaseWait,t-a.pendingRelease);
                                a.pendingRelease=-1;
                            }else a.releaseWaitTicks++;
                        }
                        Vec3d local=q.position.subtract(OFFSET);
                        double gap=q.position.distanceTo(runner.getPos());
                        boolean away=runnerStep.dotProduct(runner.getPos().subtract(q.position))>0;
                        boolean clearStill=targetDry[0]&&!exactConflict&&!nearby&&!a.named.horizontalCollision
                                &&gap>3&&away&&Math.hypot(q.step.x,q.step.z)<=.01;
                        a.clearStill=clearStill&&q.exit?a.clearStill+1:0;
                        a.maxClearStill=Math.max(a.maxClearStill,a.clearStill);
                        if(a.swam&&runnerGround&&q.support){
                            if(a.groundedAt<0)a.groundedAt=t;
                            if(!q.exit&&a.settledAt<0)a.settledAt=t;
                            if(a.settledAt>=0&&local.x>=16&&a.passageAt<0)a.passageAt=t;
                            if(a.settledAt>=0){
                                a.dryTicks++;
                                a.dryTravel+=Math.hypot(q.step.x,q.step.z);
                                if(q.nativePath){a.nativeTicks++;if(a.nativeAt<0)a.nativeAt=t;}
                                if(q.fresh)a.fresh++;
                                if(q.failed)a.failed++;
                                a.dryStill=clearStill?a.dryStill+1:0;
                                a.maxDryStill=Math.max(a.maxDryStill,a.dryStill);
                                if(a.previousNative&&!q.nativePath&&clearStill&&q.failed)a.lostNativeFresh++;
                                a.previousNative=q.nativePath;
                            }
                        }else{a.dryStill=0;a.previousNative=false;}
                        if(a.settledAt>=0&&q.wet)a.rewet++;
                        CrossedNomad.LOGGER.info(
                                "MULTI_WATER_TICK t={} world={} slot={} pos={} runner={} step={} runnerStep={} gap={} wet={} swim={} ground={} support={} runnerGround={} collision={} nearby={} exit={} plan={} index={} initialized={} claimed={} actionBlock={} stand={} source={} claim={} claimWait={} obstacleWait={} exactConflict={} blocker={} lawful={} invalid={} invalidAt={} decision={} aim={} native={} request={} owned={} fresh={} failed={} probes={} path={} clearStill={}",
                                t,now,i,local,runner.getPos().subtract(OFFSET),q.step,runnerStep,gap,q.wet,q.swim,q.ground,q.support,
                                runnerGround,a.named.horizontalCollision,nearby,q.exit,q.plan==null?0:System.identityHashCode(q.plan),
                                q.index,q.initialized,q.claimed,q.block,q.stand,q.source,q.claim,q.claimWait,q.obstacleWait,
                                exactConflict,blocker,lawful,q.invalid,q.invalidAt,q.decision,q.aim,q.nativePath,q.request,q.owned,
                                q.fresh,q.failed,q.probeCount,pathReceipt(q.path),clearStill);
                    }
                    if(t==PHYSICAL_LIMIT){
                        int exited=0,passed=0,totalExact=0,totalWait=0;
                        for(int i=0;i<N;i++){
                            Actor a=actors.get(i);
                            if(a.settledAt>=0)exited++;
                            if(a.passageAt>=0)passed++;
                            totalExact+=a.exactWaits;totalWait+=a.waits;
                            CrossedNomad.LOGGER.info("MULTI_WATER_SUMMARY slot={} swim={} groundAt={} settledAt={} passageAt={} nativeAt={} dryTicks={} nativeTicks={} fresh={} failed={} rewet={} waits={} exactWaits={} unmatchedWaits={} releases={} releaseWaitTicks={} maxReleaseWait={} overlappingClaims={} maxClearExitStill={} maxDryStill={} lostNativeFresh={} dryTravel={}",
                                    i,a.swam,a.groundedAt,a.settledAt,a.passageAt,a.nativeAt,a.dryTicks,a.nativeTicks,a.fresh,a.failed,
                                    a.rewet,a.waits,a.exactWaits,a.clearWaits,a.qualifiedReleases,a.releaseWaitTicks,a.maxReleaseWait,
                                    a.overlappingClaims,a.maxClearStill,a.maxDryStill,a.lostNativeFresh,a.dryTravel);
                        }
                        CrossedNomad.LOGGER.info("MULTI_WATER_CENSUS actors={} settled={} passed={} exactWaits={} totalWaits={} runnerTravel={} contentionQualified={}",
                                N,exited,passed,totalExact,totalWait,runnerTravel[0],totalExact>0);
                        c.assertTrue(targetDry[0]&&runnerTravel[0]>=10,"MULTI_WATER_INVALID runner did not travel on dry bank");
                        // Convert the previously observed four-actor GREEN into an
                        // actual regression. Preserve the complete physical window,
                        // input and geometry; do not pin stochastic wait counts.
                        c.assertTrue(exited==N && passed==N,
                                "MULTI_WATER_REGRESSION: all original swimmers must settle and pass the bank");
                        for (int i=0;i<N;i++) {
                            Actor a=actors.get(i);
                            c.assertTrue(a.swam && a.groundedAt>=0 && a.settledAt>=a.groundedAt
                                            && a.passageAt>=a.settledAt && a.nativeAt>=a.settledAt,
                                    "MULTI_WATER_REGRESSION: missing physical exit/native continuation slot="+i);
                            c.assertTrue(a.overlappingClaims==0 && a.rewet==0 && a.lostNativeFresh==0,
                                    "MULTI_WATER_REGRESSION: overlap, rewet, or failed native handoff slot="+i);
                        }
                        cleanup.run();c.complete();
                    }
                }catch(RuntimeException|Error failure){cleanup.run();throw failure;}
            });
        }catch(RuntimeException|Error failure){cleanup.run();throw failure;}
    }

    /** Isolated actor at the recorded four-swimmer lip. Separate batches share the fixed ramp. */
    @GameTest(templateName="crossed_nomad_gametest:large_empty", batchId="named_water_stalled_lip",
            tickLimit=740, required=true)
    public void namedRecoversFromObservedWaterSourceLip(TestContext c) {
        runStandstillBank(c, true, false);
    }

    @GameTest(templateName="crossed_nomad_gametest:large_empty", batchId="named_water_dry_lip_control",
            tickLimit=740, required=true)
    public void namedPursuesFromActuallyDryBank(TestContext c) {
        runStandstillBank(c, false, false);
    }

    @GameTest(templateName="crossed_nomad_gametest:large_empty", batchId="named_water_top_slab_control",
            tickLimit=740, required=true)
    public void namedLeavesCertifiedWaterloggedTopSlab(TestContext c) {
        runStandstillBank(c, false, true);
    }

    private static boolean liveBankCheck(Object executor, String name, BlockPos destination, boolean arrival) {
        try {
            var method = arrival
                    ? executor.getClass().getDeclaredMethod(name,BlockPos.class,boolean.class)
                    : executor.getClass().getDeclaredMethod(name,BlockPos.class);
            method.setAccessible(true);
            return (Boolean)(arrival ? method.invoke(executor,destination,true) : method.invoke(executor,destination));
        } catch (ReflectiveOperationException e) {
            throw new AssertionError("LIP_INVALID live bank check "+name,e);
        }
    }

    private void runStandstillBank(TestContext c, boolean lip, boolean slab) {
        var world=c.getWorld();
        c.assertTrue(c.getAbsolute(Vec3d.ZERO).squaredDistanceTo(OFFSET)>128*128,
                "MULTI_WATER_INVALID fixed arena overlaps ordinary tests");
        var forced=new java.util.ArrayList<ChunkPos>();
        var actors=new java.util.ArrayList<Actor>();
        PlayerEntity runner=c.createMockPlayer(GameMode.SURVIVAL);
        Runnable cleanup=()->{
            for (Actor a:actors) a.named.discard();
            runner.discard();
            for (ChunkPos chunk:forced) world.setChunkForced(chunk.x,chunk.z,false);
        };
        try {
            for(int x=12;x<=13;x++){
                ChunkPos chunk=new ChunkPos(x,12);
                if(!world.getForcedChunks().contains(chunk.toLong())){
                    world.setChunkForced(chunk.x,chunk.z,true); forced.add(chunk);
                }
                world.getChunk(chunk.x,chunk.z);
            }
            UUID[] actorId={null};
            boolean[] gate={false};
            Vec3d start=OFFSET.add(lip?13.994443498873693:14.5,6,8.536386364600475);
            int[] setup={0},elapsed={0},results={0},active={0},still={0};
            long[] previousWorld={world.getTime()};
            boolean[] east={false};
            double[] runnerTravel={0};
            c.runAtEveryTick(()->{
                try {
                    long now=world.getTime();
                    if(actors.isEmpty()){
                        boolean poolReady=world.isChunkLoaded(new ChunkPos(12,12).toLong());
                        boolean bankReady=world.isChunkLoaded(new ChunkPos(13,12).toLong());
                        if (!poolReady || !bankReady) {
                            if(setup[0]==0||setup[0]%20==0) CrossedNomad.LOGGER.info(
                                    "BANK_LIP_CHUNK_WAIT lip={} setup={} pool={} bank={}",lip,setup[0],poolReady,bankReady);
                            c.assertTrue(++setup[0]<READY_LIMIT,"LIP_INVALID chunk readiness limit");
                            // The chunk itself is there long before. What is missing is the notice that entities may be
                            // loaded in it, and that waits in the server's queue, which a busy server gets to only now
                            // and then. Let it work off what is waiting.
                            long until=System.nanoTime()+5_000_000L;
                            world.getServer().runTasks(()->System.nanoTime()>=until);
                            return;
                        }
                        // Identical broad ramp profile to the existing solitary control.
                        for(int x=0;x<32;x++) for(int z=0;z<16;z++) for(int y=0;y<16;y++)
                            world.setBlockState(ORIGIN.add(x,y,z),Blocks.AIR.getDefaultState(),3);
                        for(int x=1;x<=30;x++) for(int z=1;z<=14;z++){
                            world.setBlockState(ORIGIN.add(x,1,z),Blocks.STONE.getDefaultState(),3);
                            int bottom=x<=10?2:x==11?3:x==12?4:x==13?5:6;
                            for(int y=2;y<=5;y++){
                                boolean wall=x==1||z==1||z==14;
                                world.setBlockState(ORIGIN.add(x,y,z),
                                        (wall||y<bottom?Blocks.STONE:Blocks.WATER).getDefaultState(),3);
                            }
                        }
                        var slabState=Blocks.STONE_SLAB.getDefaultState()
                                .with(net.minecraft.state.property.Properties.SLAB_TYPE,net.minecraft.block.enums.SlabType.TOP)
                                .with(net.minecraft.state.property.Properties.WATERLOGGED,true);
                        if(slab)world.setBlockState(ORIGIN.add(14,5,8),slabState,3);
                        runner.refreshPositionAndAngles(OFFSET.add(23.87999999999954,6,7.5),0,0);
                        runner.setInvulnerable(true);
                        NamedCrewCrossedEntity n=new NamedCrewCrossedEntity(ModEntities.NAMED_CREW_CROSSED,world);
                        GameTestEntityAccess.restoreDefaultGoals(n);
                        GameTestEntityAccess.clearTargetGoals(n);
                        double startX=lip?13.994443498873693:14.5;
                        n.refreshPositionAndAngles(OFFSET.add(startX,6,8.536386364600475),-90,0);
                        n.setPersistent();
                        n.refreshBuildBlockBudget();
                        n.setTarget(runner);
                        n.getTraversalGoal().p43EnableGameTestEvents();
                        Actor a=new Actor(n);
                        actors.add(a);
                        c.assertTrue(world.spawnEntity(n),"LIP_INVALID spawn failed");
                        actorId[0]=n.getUuid();
                        Vec3d actual=n.getPos();
                        var destination=ORIGIN.add(14,6,8);
                        Object executor=read(read(n.getTraversalGoal(),"waterExit"),"executor");
                        boolean source=(Boolean)call(executor,"isWaterAtCurrentFeet");
                        boolean supported=fullStoneSupport(n);
                        double distanceSquared=actual.squaredDistanceTo(Vec3d.ofBottomCenter(destination));
                        boolean dryStone=world.getBlockState(destination.down()).isOf(Blocks.STONE);
                        boolean sourceBlock=world.getBlockState(n.getBlockPos().down()).isOf(lip?Blocks.WATER:Blocks.STONE);
                        boolean atRest=n.getVelocity().lengthSquared()<1e-8;
                        boolean certified=liveBankCheck(executor,"isLiveStandStaticallySafe",destination,false);
                        boolean waterWaypoint=liveBankCheck(executor,"isLiveWaterWaypointSafe",destination,false);
                        boolean validSlab=world.getBlockState(destination.down()).equals(slabState)
                                && world.getFluidState(destination.down()).isIn(net.minecraft.registry.tag.FluidTags.WATER)
                                && world.getFluidState(destination).isEmpty()
                                && n.getBlockPos().equals(destination);
                        gate[0]=liveBankCheck(executor,"isAtWaterExitWaypoint",destination,true);
                        String detail="lip="+lip+" slab="+slab+" certified="+certified+" waterWaypoint="+waterWaypoint
                                +" arrived="+gate[0]+" validSlab="+validSlab+" actor="+actual.subtract(OFFSET)+" feet="+n.getBlockPos()
                                +" source="+source+" fullStone="+supported+" d2="+distanceSquared
                                +" dryStone="+dryStone+" sourceBlock="+sourceBlock+" rest="+atRest
                                +" velocity="+n.getVelocity()+" floor="+world.getBlockState(n.getBlockPos().down())
                                +" loaded="+world.isChunkLoaded(new ChunkPos(n.getBlockPos()).toLong())
                                +" inBuildLimit="+world.isInBuildLimit(n.getBlockPos())
                                +" inBorder="+world.getWorldBorder().contains(n.getBlockPos())+" setup="+setup[0];
                        CrossedNomad.LOGGER.info("BANK_LIP_START {}",detail);
                        c.assertTrue(actual.squaredDistanceTo(start)<1e-16 && distanceSquared<=.36 && atRest
                                && certified && !waterWaypoint && (slab ? source && validSlab && !supported
                                : source==lip && supported!=lip && dryStone && sourceBlock), "LIP_INVALID "+detail);
                        previousWorld[0]=now;
                        return;
                    }
                    Actor a=actors.get(0);
                    NamedCrewCrossedEntity n=a.named;
                    UUID id=actorId[0];
                    Object executor=read(read(n.getTraversalGoal(),"waterExit"),"executor");
                    boolean clock=now-previousWorld[0]==1;
                    previousWorld[0]=now;
                    Receipt q=observe(a,runner,world,now,clock,ledger(world).get(id));
                    var goal=n.getTraversalGoal();
                    for(var event:goal.p43DrainGameTestEvents()) {
                        if ("RESULT".equals(event.get("type")) && "WATER_EXIT".equals(event.get("site"))
                                && "ACTION".equals(event.get("outcome"))) results[0]++;
                    }
                    c.assertTrue(n.getUuid().equals(id)&&n.isAlive()&&runner.isAlive()
                            &&q.step.length()<=1.1 && n.getBuildBlocksAvailable()==a.budget
                            && !goal.isConstructionActive() && !goal.isBreachActive() && !goal.isOpeningActive()
                            && !world.getBlockCollisions(n,n.getBoundingBox().contract(.015)).iterator().hasNext(),
                            "LIP_INVALID identity, collision, position jump or mutation");
                    if(elapsed[0]==0&&(!q.ticking||!q.live)){
                        c.assertTrue(++setup[0]<READY_LIMIT,"LIP_INVALID no autonomous pursuit");
                        return;
                    }
                    int t=++elapsed[0];
                    c.assertTrue(q.ticking&&q.live,"LIP_INVALID actor tick or same target lost");
                    Vec3d before=runner.getPos();
                    double x=before.x-OFFSET.x;
                    if(x>=28.5)east[0]=false;
                    if(x<=20)east[0]=true;
                    runner.move(MovementType.SELF,new Vec3d(east[0]?.32:-.22,-.08,0));
                    Vec3d step=runner.getPos().subtract(before);
                    c.assertTrue(step.length()<=1.1 && runner.isOnGround()
                            && world.getFluidState(runner.getBlockPos()).isEmpty(),"LIP_INVALID runner");
                    runnerTravel[0]+=Math.hypot(step.x,step.z);
                    if(q.exit)active[0]++;
                    if(q.ground&&!q.wet&&!q.swim&&!q.support&&q.position.distanceTo(start)<.01)still[0]++;
                    if(q.support) {
                        if(a.groundedAt<0)a.groundedAt=t;
                        if(!q.exit&&a.settledAt<0)a.settledAt=t;
                        if(a.settledAt>=0 && q.position.x-OFFSET.x>=16 && a.passageAt<0)a.passageAt=t;
                        if(a.settledAt>=0 && q.nativePath && a.nativeAt<0)a.nativeAt=t;
                    }
                    if(a.settledAt>=0&&q.wet)a.rewet++;
                    if(t<=12||t%50==0)CrossedNomad.LOGGER.info(
                            "BANK_LIP_TICK lip={} t={} pos={} waterSource={} grounded={} support={} exit={} claim={} actionResults={} probes={} request={} invalidAt={}",
                            lip,t,q.position.subtract(OFFSET),call(executor,"isWaterAtCurrentFeet"),
                            q.ground,q.support,q.exit,q.claim,results[0],q.probeCount,q.request,q.invalidAt);
                    if(t==PHYSICAL_LIMIT){
                        CrossedNomad.LOGGER.info(
                                "BANK_LIP_SUMMARY lip={} grounded={} settled={} passed={} native={} rewet={} actionResults={} active={} still={} probes={} runnerTravel={} pos={}",
                                lip,a.groundedAt,a.settledAt,a.passageAt,a.nativeAt,a.rewet,
                                results[0],active[0],still[0],q.probeCount,runnerTravel[0],q.position.subtract(OFFSET));
                        CrossedNomad.LOGGER.info("BANK_GATE_SUMMARY lip={} slab={} arrived={} required={}",
                                lip,slab,gate[0],!lip);
                        c.assertTrue(runnerTravel[0]>=10,"LIP_INVALID inadequate target motion");
                        c.assertTrue(gate[0]!=lip,"BANK_GATE_RED lip="+lip+" slab="+slab+" arrived="+gate[0]);
                        c.assertTrue(a.groundedAt>=0&&a.settledAt>=a.groundedAt&&a.passageAt>=a.settledAt
                                &&a.nativeAt>=a.settledAt&&a.rewet==0,
                                "BANK_LIP_RED lip="+lip+" slab="+slab+" no fully supported dry passage and native continuation");
                        cleanup.run();c.complete();
                    }
                } catch(RuntimeException|Error failure){cleanup.run();throw failure;}
            });
        } catch(RuntimeException|Error failure){cleanup.run();throw failure;}
    }

    private static Receipt observe(Actor a,PlayerEntity runner,ServerWorld world,long now,boolean clock,Claim claim){
        var n=a.named;var goal=n.getTraversalGoal();
        var control=(CrossedGroundMoveControl)n.getMoveControl();
        Vec3d step=n.getPos().subtract(a.previous);
        boolean ticking=clock&&n.age-a.age==1&&world.getEntity(n.getUuid())==n;
        a.age=n.age;a.previous=n.getPos();
        boolean live=n.isAlive()&&runner.isAlive()&&n.getTarget()==runner&&goal.getObjective()!=null
                &&goal.getObjective().target()==runner&&GameTestEntityAccess.runningMoveGoals(n).contains(goal);
        boolean wet=n.isTouchingWater(),swim=control.isSwimPursuitActive(),ground=n.isOnGround();
        boolean support=ground&&!wet&&!swim&&n.getX()-OFFSET.x>=14.3&&fullStoneSupport(n);
        Path path=n.getNavigation().getCurrentPath();
        long request=n.getNavigation() instanceof CrossedNavigationRequest nav?nav.crossedNomad$getRequestRevision():Long.MIN_VALUE;
        long owned=(Long)read(goal,"ownedRequest");
        boolean nativePath=path!=null&&!path.isFinished()&&path.reachesTarget()&&path==read(goal,"ownedPath")&&request==owned&&request>=0;
        long count=goal.getFreshProbeCount();
        boolean fresh=count>a.probes&&(Long)read(goal,"lastFreshProbeAt")==now;
        a.probes=count;
        boolean failed=fresh&&String.valueOf(read(goal,"lastProbe")).equals("FAILED");
        Object executor=read(read(goal,"waterExit"),"executor"),plan=read(executor,"plan");
        int index=(Integer)read(executor,"actionIndex");
        Object action=null;
        if(plan!=null){
            var actions=(java.util.List<?>)call(plan,"actions");
            if(index>=0&&index<actions.size())action=actions.get(index);
        }
        return new Receipt(live,ticking,wet,swim,ground,support,goal.isWaterExitActive(),nativePath,fresh,failed,plan,index,
                (Integer)read(executor,"initializedActionIndex"),(Integer)read(executor,"claimedActionIndex"),
                (Long)read(executor,"claimWaitExpiresAt"),(Long)read(executor,"dynamicObstacleWaitExpiresAt"),
                action==null?null:(BlockPos)call(action,"sourcePos"),action==null?null:(BlockPos)call(action,"blockPos"),
                action==null?null:(BlockPos)call(action,"standPos"),read(executor,"lastInvalidation"),
                (Long)read(executor,"lastInvalidationAt"),read(executor,"lastDecision"),claim,n.getPos(),step,
                new Vec3d(control.getTargetX(),control.getTargetY(),control.getTargetZ()),count,request,owned,path);
    }

    private static boolean fullStoneSupport(NamedCrewCrossedEntity n){
        if(Math.abs(n.getY()-(OFFSET.y+6))>.001)return false;
        var b=n.getBoundingBox();
        for(int x=(int)Math.floor(b.minX+1e-6);x<=(int)Math.floor(b.maxX-1e-6);x++)
            for(int z=(int)Math.floor(b.minZ+1e-6);z<=(int)Math.floor(b.maxZ-1e-6);z++){
                BlockPos p=new BlockPos(x,(int)(OFFSET.y+5),z);
                if(!n.getWorld().getBlockState(p).isOf(Blocks.STONE)||!n.getWorld().getFluidState(p.up()).isEmpty())return false;
            }
        return true;
    }

    /** Raw read-only ledger snapshot on the server thread. No cleanup or ownership calls. */
    private static Map<UUID,Claim> ledger(ServerWorld world){
        synchronized(CrossedTerrainCoordinator.class){
            var servers=(Map<?,?>)readStatic(CrossedTerrainCoordinator.class,"SERVER_STATES");
            Object server=servers.get(world.getServer());
            if(server==null)return Map.of();
            Object dim=((Map<?,?>)read(server,"dimensions")).get(world.getRegistryKey());
            if(dim==null)return Map.of();
            var claims=(Map<?,?>)read(dim,"claimsByOwner");
            Map<UUID,Claim> result=new java.util.HashMap<>();
            for(var e:claims.entrySet()){
                Object c=e.getValue();
                result.put((UUID)e.getKey(),new Claim((BlockPos)call(c,"actionBlock"),(BlockPos)call(c,"standCell"),
                        (Long)call(c,"expiresAt"),(Long)call(c,"sequence"),String.valueOf(call(c,"actionType"))));
            }
            return result;
        }
    }

    private static String pathReceipt(Path p){
        return p==null?"none":System.identityHashCode(p)+":"+p.getCurrentNodeIndex()+"/"+p.getLength()
                +":"+p.reachesTarget()+":"+p.isFinished()+":"+(p.getEnd()==null?"none":p.getEnd().getBlockPos());
    }
    private static Object readStatic(Class<?> type,String name){
        try{var f=type.getDeclaredField(name);f.setAccessible(true);return f.get(null);}
        catch(ReflectiveOperationException e){throw new AssertionError("MULTI_WATER_INVALID ledger field "+name,e);}
    }
    private static Object read(Object o,String name){
        for(Class<?> type=o.getClass();type!=null;type=type.getSuperclass()){
            try{var f=type.getDeclaredField(name);f.setAccessible(true);return f.get(o);}
            catch(NoSuchFieldException absent){}
            catch(ReflectiveOperationException e){throw new AssertionError("MULTI_WATER_INVALID field "+name,e);}
        }
        throw new AssertionError("MULTI_WATER_INVALID missing field "+name);
    }
    private static Object call(Object o,String name){
        try{var m=o.getClass().getDeclaredMethod(name);m.setAccessible(true);return m.invoke(o);}
        catch(ReflectiveOperationException e){throw new AssertionError("MULTI_WATER_INVALID method "+name,e);}
    }
}
